package com.aped.claim;

import feign.FeignException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 理赔跨服务对账（2026-12-08，邮件第 3 项）：定时扫描审批两步写之间崩溃留下的单边状态并修复。
 *
 * 背景：/claims/approve 赔付是「先推运单已关闭（可失败步），再落本地理赔单，
 * 再回写异常单状态」的串行多写，无分布式事务；进程在任意两步之间崩溃都会留下单边状态。
 * 修复只做「本地已落库、能证明审批已完成」的单边；无法从状态本身区分「崩溃」与
 * 「合法独立关单」的，一律只上报、不自动改（见 decide 的 FLAG 分支）。
 *
 * 规则（decide，纯函数，可单测）：
 *   ① 理赔单已赔付，但异常单不是已理赔 → 把异常单补成已理赔（FIX_PAID）。
 *      理赔单的「已赔付」是审批已完成的 durable 事实，跟进的异常侧回写丢了，补写是安全的；
 *      补写是幂等赋值（目标值固定），与正在进行的审批并发跑也不会写坏。
 *   ② 理赔单已驳回，但异常单不是待处理 → 把异常单补成待处理（FIX_REJECTED），同理。
 *   ③ 理赔单待审批，但运单已是已关闭 → 只上报（FLAG_PENDING_CLOSED），不自动赔付。
 *      运单关单有多个合法来源（理赔审批、异常直接关闭、签收后关单），光看状态分不清
 *      是「审批在推完运单后崩了」还是「运单被别的路径合法关闭」；自动赔付会错付，
 *      须人工复核（上报里带异常单状态：异常单已关闭说明是异常关闭流；仍是待审批则存疑）。
 *   其余状态一致 → 不动。
 * 不补轨迹事件与通知：那两步是 append-only 旁路，崩了只会少一条日志/通知；
 * 自动重发会造重复记录，宁可缺一条也不多一条；修复时记日志，人工可按需补。
 *
 * 运行：默认启动 1 分钟后首跑、之后每 10 分钟一轮（application.yml 的 aped.reconcile.* 可改）；
 * 单个下游不可用只跳过当事理赔单、整轮继续；每轮结果记 info 日志，并可通过
 * GET /internal/reconcile/last 查看、GET /internal/reconcile/run 手动触发。
 */
@Component
public class ClaimReconciler {

    private static final Logger log = LoggerFactory.getLogger(ClaimReconciler.class);
    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    /** 下游服务不可用（区别于业务拒绝/不存在）。 */
    private static final class Down extends RuntimeException {
        Down(String name) { super(name); }
    }

    /** 对账动作：修赔付 / 修驳回 / 上报待复核 / 不动 / 跳过。 */
    enum Action { FIX_PAID, FIX_REJECTED, FLAG_PENDING_CLOSED, OK, SKIP }

    /**
     * 纯决策函数：给定三方状态，返回动作。不碰网络与数据库，单测直接覆盖。
     * exceptionStatus 为 null 表示异常单读不到；waybillStatus 为 null 表示运单读不到
     * （只在理赔单待审批时才需要运单状态，其余分支传 null 即可）。
     */
    static Action decide(String claimStatus, String exceptionStatus, String waybillStatus) {
        if ("已赔付".equals(claimStatus)) {
            if (exceptionStatus == null) return Action.SKIP;
            return "已理赔".equals(exceptionStatus) ? Action.OK : Action.FIX_PAID;
        }
        if ("已驳回".equals(claimStatus)) {
            if (exceptionStatus == null) return Action.SKIP;
            return "待处理".equals(exceptionStatus) ? Action.OK : Action.FIX_REJECTED;
        }
        if ("待审批".equals(claimStatus)) {
            if (waybillStatus == null) return Action.SKIP;
            return "已关闭".equals(waybillStatus) ? Action.FLAG_PENDING_CLOSED : Action.OK;
        }
        return Action.OK;
    }

    /** 一轮对账的结果汇总（toMap 供内部接口返回）。 */
    public static class Summary {
        public int scanned;
        public int fixedPaid;
        public int fixedRejected;
        public int flagged;
        public int skipped;
        public final List<String> flaggedClaims = new ArrayList<>();
        public String finishedAt;

        public Map<String, Object> toMap() {
            return Map.of(
                    "scanned", scanned,
                    "fixedPaid", fixedPaid,
                    "fixedRejected", fixedRejected,
                    "flagged", flagged,
                    "skipped", skipped,
                    "flaggedClaims", List.copyOf(flaggedClaims),
                    "finishedAt", finishedAt == null ? "" : finishedAt);
        }
    }

    private final ClaimStore store;
    private final ExceptionClient exceptionClient;
    private final BillingClient billingClient;

    private volatile Summary lastSummary = new Summary();

    public ClaimReconciler(ClaimStore store, ExceptionClient exceptionClient, BillingClient billingClient) {
        this.store = store;
        this.exceptionClient = exceptionClient;
        this.billingClient = billingClient;
    }

    public Summary lastSummary() {
        return lastSummary;
    }

    @Scheduled(fixedDelayString = "${aped.reconcile.interval-ms:600000}",
            initialDelayString = "${aped.reconcile.initial-delay-ms:60000}")
    public void scheduled() {
        Summary s = reconcile();
        log.info("理赔对账完成：扫描 {} 单，修复赔付 {} 单、修复驳回 {} 单，上报待复核 {} 单，跳过 {} 单",
                s.scanned, s.fixedPaid, s.fixedRejected, s.flagged, s.skipped);
    }

    /** 跑一轮对账并返回汇总；下游单点失败只跳过当事理赔单，不中断整轮。 */
    public Summary reconcile() {
        Summary s = new Summary();
        List<Claim> claims;
        synchronized (ClaimStore.lock) {
            claims = new ArrayList<>(store.all());
        }
        s.scanned = claims.size();
        for (Claim c : claims) {
            try {
                reconcileOne(c, s);
            } catch (Down d) {
                s.skipped++;
                log.warn("理赔对账跳过理赔单 {}（{}暂不可用）", c.getId(), d.getMessage());
            } catch (Exception e) {
                s.skipped++;
                log.warn("理赔对账跳过理赔单 {}（{}）", c.getId(), e.toString());
            }
        }
        s.finishedAt = LocalDateTime.now().format(FMT);
        lastSummary = s;
        return s;
    }

    private void reconcileOne(Claim c, Summary s) {
        Map<String, Object> ex = fetchException(c.getExceptionId());
        String exStatus = ex == null ? null : ClaimJson.asString(ex.get("status"));
        if ("已赔付".equals(c.getStatus()) || "已驳回".equals(c.getStatus())) {
            // 已落库的终态：只凭异常单状态就能决策，不用查运单
            Action a = decide(c.getStatus(), exStatus, null);
            if (a == Action.FIX_PAID) {
                updateException(c.getExceptionId(), Map.of("status", "已理赔"));
                s.fixedPaid++;
                log.info("理赔对账修复：理赔单 {} 已赔付，异常单 {} 由 {} 补成已理赔",
                        c.getId(), c.getExceptionId(), exStatus);
            } else if (a == Action.FIX_REJECTED) {
                updateException(c.getExceptionId(), Map.of("status", "待处理"));
                s.fixedRejected++;
                log.info("理赔对账修复：理赔单 {} 已驳回，异常单 {} 由 {} 补成待处理",
                        c.getId(), c.getExceptionId(), exStatus);
            } else if (a == Action.SKIP) {
                s.skipped++;
            }
            return;
        }
        if (!"待审批".equals(c.getStatus())) return;
        // 待审批：必须先查运单状态才能决策（运单号在异常单里）；关了就上报、不自动赔付。
        String waybillNo = ex == null ? null : ClaimJson.asString(ex.get("waybill_no"));
        if (waybillNo == null || waybillNo.isBlank()) {
            s.skipped++;
            return;
        }
        Map<String, Object> wb = fetchWaybill(waybillNo);
        String wbStatus = wb == null ? null : ClaimJson.asString(wb.get("status"));
        Action a = decide(c.getStatus(), exStatus, wbStatus);
        if (a == Action.FLAG_PENDING_CLOSED) {
            s.flagged++;
            s.flaggedClaims.add("claim=" + c.getId() + ",waybill=" + waybillNo
                    + ",exceptionStatus=" + exStatus);
            log.warn("理赔对账上报：理赔单 {} 待审批但运单 {} 已关闭（异常单状态 {}），需人工复核，"
                    + "不自动赔付", c.getId(), waybillNo, exStatus);
        } else if (a == Action.SKIP) {
            s.skipped++;
        }
    }

    /** 取异常单整行：不存在/读不到返回 null；服务异常抛 Down。 */
    private Map<String, Object> fetchException(long id) {
        Map<String, Object> resp;
        try {
            resp = exceptionClient.get(id);
        } catch (FeignException e) {
            if (e.status() == 404) return null;
            throw new Down("异常服务");
        } catch (Exception e) {
            throw new Down("异常服务");
        }
        return ClaimJson.dataMap(resp);
    }

    /** 回写异常单字段：失败抛 Down。 */
    private void updateException(long id, Map<String, Object> fields) {
        try {
            exceptionClient.updateStatus(id, fields);
        } catch (Exception e) {
            throw new Down("异常服务");
        }
    }

    /** 取运单整行：不存在/读不到返回 null；服务异常抛 Down。 */
    private Map<String, Object> fetchWaybill(String no) {
        Map<String, Object> resp;
        try {
            resp = billingClient.getWaybill(no);
        } catch (FeignException e) {
            if (e.status() == 404) return null;
            throw new Down("运单服务");
        } catch (Exception e) {
            throw new Down("运单服务");
        }
        return ClaimJson.dataMap(resp);
    }
}

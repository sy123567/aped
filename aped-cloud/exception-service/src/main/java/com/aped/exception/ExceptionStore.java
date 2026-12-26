package com.aped.exception;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 异常件数据层（落库版，2026-12-08）：原内存 List + AtomicLong 改为 MySQL 库
 *（spring-boot-starter-data-jpa + MySQL，库 aped_exception，重启不丢）。
 * 对外形态不变：ID 由库自增（重启后继续递增，不再从 1 重排）；列表 id 倒序；
 * createdAt/closedAt 仍为 "yyyy-MM-dd HH:mm:ss" 字符串。
 * 种子：db.js 里 exceptions 表无种子行，表空时不播种（与 notify-service 同口径）。
 * 本地事件日志（events 表的本服务子集）同样落库：track 不可用时详情与安检兜底的
 * 降级读源重启后仍在；全量轨迹仍归 track-service，详情优先读 track 的逻辑不动。
 * ClaimEngine 是只读的，不动；异常登记/关闭的状态链、定责试算口径一字不动。
 */
@Component
public class ExceptionStore {

    static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    static String now() {
        return LocalDateTime.now().format(FMT);
    }

    /** JSON 数字输出：整数不带小数点（等价 JS 数字序列化），其余原样。 */
    static Object num(double v) {
        if (v == Math.rint(v) && Math.abs(v) < 1e15) return (long) v;
        return v;
    }

    static final Object lock = new Object();

    private final ExceptionRepository exceptions;
    private final ExceptionEventRepository events;
    private final org.springframework.beans.factory.ObjectProvider<ExceptionCreateTx> createTx;

    public ExceptionStore(ExceptionRepository exceptions, ExceptionEventRepository events,
                          org.springframework.beans.factory.ObjectProvider<ExceptionCreateTx> createTx) {
        this.exceptions = exceptions;
        this.events = events;
        this.createTx = createTx;
    }

    /* ---------------- 异常单 ---------------- */

    /** 异常列表（ORDER BY id DESC）；waybillNo 为空时返回全部。 */
    public List<ExceptionRecord> list(String waybillNo) {
        if (waybillNo == null || waybillNo.isEmpty()) {
            return exceptions.findAllByOrderByIdDesc();
        }
        return exceptions.findByWaybillNoOrderByIdDesc(waybillNo);
    }

    /** 异常单全量，插入序 = id 升序（内部接口聚合用）。 */
    public List<ExceptionRecord> listAll() {
        return exceptions.findAllByOrderByIdAsc();
    }

    public ExceptionRecord byId(long id) {
        return exceptions.findById(id).orElse(null);
    }

    public ExceptionRecord lockById(long id) {
        return exceptions.findForUpdate(id).orElse(null);
    }

    /** 登记异常单：status='待处理'、severity 默认 '中度'、photos/closed_at 为空（原版默认值）。 */
    @Transactional
    public ExceptionRecord create(String waybillNo, String type, String photos, String descText) {
        ExceptionRecord r = new ExceptionRecord();
        r.setWaybillNo(waybillNo);
        r.setType(type);
        r.setPhotos(photos == null ? "" : photos);
        r.setDescText(descText == null ? "" : descText);
        r.setStatus("待处理");
        r.setCreatedAt(now());
        r.setClosedAt(null);
        r.setSeverity("中度");
        return exceptions.save(r);
    }

    /**
     * 同一运单若已有未关闭异常单则返回该单。并发插入靠未关闭运单唯一约束挡住，
     * 冲突后在新事务读取已有单。
     */
    public ExceptionRecord createOrGetOpen(String waybillNo, String type, String photos, String descText) {
        ExceptionCreateTx tx = createTx.getIfAvailable();
        if (tx == null) {
            return create(waybillNo, type, photos, descText);
        }
        try {
            return tx.insertLocked(waybillNo, type, photos, descText);
        } catch (org.springframework.dao.DataIntegrityViolationException
                 | org.springframework.dao.CannotAcquireLockException e) {
            for (int i = 0; i < 8; i++) {
                ExceptionRecord raced = tx.findOpen(waybillNo);
                if (raced != null) return raced;
                try {
                    Thread.sleep(20);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    throw e;
                }
            }
            throw e;
        }
    }

    /** 回写异常单（关闭/理赔回写的状态、severity、closed_at 变更）。 */
    @Transactional
    public ExceptionRecord save(ExceptionRecord r) {
        return exceptions.save(r);
    }

    /** 补偿删除：登记后推运单状态失败时整单回滚（等价原版事务回滚语义）。 */
    @Transactional
    public void deleteById(long id) {
        exceptions.deleteById(id);
    }

    /* ---------------- 本地轨迹事件日志 ---------------- */

    /** 对应 helpers.event()：写一条轨迹事件（须在 lock 内调用）。 */
    @Transactional
    public ExceptionEvent addEvent(String waybillNo, String node, String descText) {
        return addEvent(waybillNo, node, descText, null);
    }

    /** 同上，带 order_no（理赔流程写事件时用；异常登记/关闭时 order_no 为空）。 */
    @Transactional
    public ExceptionEvent addEvent(String waybillNo, String node, String descText, String orderNo) {
        ExceptionEvent e = new ExceptionEvent();
        e.setWaybillNo(waybillNo == null ? "" : waybillNo);
        e.setOrderNo(orderNo);
        e.setNode(node);
        e.setDescText(descText);
        e.setCreatedAt(now());
        return events.save(e);
    }

    /** 某运单的全部事件（ORDER BY id，同原版详情查询）。 */
    public List<ExceptionEvent> eventsOf(String waybillNo) {
        if (waybillNo == null) return List.of();
        return events.findByWaybillNoOrderByIdAsc(waybillNo);
    }
}

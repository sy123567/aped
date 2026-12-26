package com.aped.claim;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 理赔单数据层（落库版，2026-12-08）：原内存 List + AtomicLong 改为 MySQL 库
 *（spring-boot-starter-data-jpa + MySQL，库 aped_claim，重启不丢）。
 * 对外形态不变：ID 由库自增（重启后继续递增，不再从 1 重排）；列表按 id 倒序；
 * paidAt 仍为 "yyyy-MM-dd HH:mm:ss" 字符串。种子：原版 db.js 的 claims 表无种子行，
 * 表建好即为空，无需播种（表空才播的规则下播种集为空）。
 * 审批顺序一字不动：赔付先经 billing 状态机推运单“已关闭”（可失败步先行），
 * 成功后再落理赔单已赔付/异常转已理赔——该顺序在 ClaimController 里，不在本类改。
 */
@Component
public class ClaimStore {

    static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    static String now() {
        return LocalDateTime.now().format(FMT);
    }

    /** JSON 数字输出：整数不带小数点（等价 JS 数字序列化），其余原样。 */
    static Object num(double v) {
        if (v == Math.rint(v) && Math.abs(v) < 1e15) return (long) v;
        return v;
    }

    private final ClaimRepository repo;

    public ClaimStore(ClaimRepository repo) {
        this.repo = repo;
    }

    /** 全店单一锁：多行写按原版 tx() 的串行语义处理（跨服务写链无分布式事务，同批次 3/4 口径）。 */
    static final Object lock = new Object();

    /** 全部理赔单（调用方自行按 id 倒序，沿用原版 ORDER BY c.id DESC）。 */
    public List<Claim> all() {
        return repo.findAll();
    }

    public Claim byId(long id) {
        return repo.findById(id).orElse(null);
    }

    public Claim lockById(long id) {
        return repo.findForUpdate(id).orElse(null);
    }

    public Claim activeByException(long exceptionId) {
        return repo.findByActiveExceptionId(exceptionId).orElse(null);
    }

    public List<Claim> byException(long exceptionId) {
        return repo.findByExceptionIdOrderByIdDesc(exceptionId);
    }

    /** 新增或更新一行（ID 由库自增生成；调用方在 synchronized(lock) 内调用以保串行语义）。 */
    @Transactional
    public Claim save(Claim claim) {
        return repo.save(claim);
    }
}

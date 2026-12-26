package com.aped.order;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 订单服务数据层（落库版，2026-12-08）：原内存 List + AtomicLong 改为 MySQL 库
 *（spring-boot-starter-data-jpa + MySQL，库 aped_order，重启不丢）。
 * 对外形态不变：字段顺序与原内存 Map 一致；weight / est_fee 整数时仍以不带小数点的
 * 长整型返回（与原版 JS 数字形态一致）；created_at / cancelled_at 仍为
 * "yyyy-MM-dd HH:mm:ss" 字符串；ID 由库自增（重启后继续递增，不再从 1 重排）。
 * 订单无种子行（db.js 里 orders 表只有建表），启动时不播种。
 * OrderData 的 customers / service_areas 只是只读判定副本，保留为常量不动（见 OrderData）。
 */
@Component
public class OrderStore {

    static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    static String now() {
        return LocalDateTime.now().format(FMT);
    }

    private final OrderRepository repo;
    private final OrderNoAllocator allocator;

    public OrderStore(OrderRepository repo, OrderNoAllocator allocator) {
        this.repo = repo;
        this.allocator = allocator;
    }

    /** JSON 数值形态与 JS 一致：整数不带小数点（与原版 PricingNum.of 同口径）。 */
    private static Object jsNum(Double v) {
        if (v == null) return null;
        if (v == Math.rint(v) && Math.abs(v) < 1e15) return (long) v.doubleValue();
        return v;
    }

    /** 实体 → 原内存 Map 形态（字段顺序与原版一致）。 */
    public static Map<String, Object> toMap(Order o) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", o.getId());
        m.put("order_no", o.getOrderNo());
        m.put("customer_id", o.getCustomerId());
        m.put("sender", o.getSender());
        m.put("recv_name", o.getRecvName());
        m.put("recv_phone", o.getRecvPhone());
        m.put("recv_addr", o.getRecvAddr());
        m.put("category", o.getCategory());
        m.put("weight", jsNum(o.getWeight()));
        m.put("slot", o.getSlot());
        m.put("status", o.getStatus());
        m.put("created_at", o.getCreatedAt());
        m.put("est_fee", jsNum(o.getEstFee()));
        m.put("area_note", o.getAreaNote());
        m.put("cancel_reason", o.getCancelReason());
        m.put("cancelled_at", o.getCancelledAt());
        return m;
    }

    @Transactional
    public Order save(Order order) {
        return repo.save(order);
    }

    /** 新订单在前。 */
    public List<Order> listDesc() {
        return repo.findAllByOrderByIdDesc();
    }

    public Order byId(long id) {
        return repo.findById(id).orElse(null);
    }

    public Order byOrderNo(String orderNo) {
        return repo.findByOrderNo(orderNo);
    }

    public long countByStatus(String status) {
        return repo.countByStatus(status);
    }

    /**
     * 订单号：SO + yymmdd + 8 位日流水（Asia/Shanghai 日切）。
     * 第 1 步改为号段表发号，见 OrderNoAllocator。
     */
    public String nextOrderNo() {
        return allocator.next();
    }

    /**
     * 条件回写状态：仅当当前状态等于 expected 时更新。
     * 返回更新后的行；订单不存在返回 null；状态不匹配抛 IllegalStateException。
     */
    @Transactional
    public Order setStatus(long id, String expected, String status) {
        Order o = repo.findForUpdate(id).orElse(null);
        if (o == null) return null;
        if (expected != null && !expected.equals(o.getStatus())) {
            throw new IllegalStateException("订单状态为「" + o.getStatus() + "」，不能变更为「" + status + "」");
        }
        o.setStatus(status);
        return repo.save(o);
    }

    /** 兼容旧调用：不校验前置状态（内部接口已改为带 expected 的版本）。 */
    @Transactional
    public Order setStatus(long id, String status) {
        Order o = repo.findForUpdate(id).orElse(null);
        if (o == null) return null;
        o.setStatus(status);
        return repo.save(o);
    }

    /** 客户取消：仅待派单/待揽收可取消。 */
    @Transactional
    public Order cancel(long id, String reason, String cancelledAt) {
        Order o = repo.findForUpdate(id).orElse(null);
        if (o == null) return null;
        if ("已取消".equals(o.getStatus())) {
            throw new IllegalStateException("该订单已取消");
        }
        if (!"待派单".equals(o.getStatus()) && !"待揽收".equals(o.getStatus())) {
            throw new IllegalStateException("订单已" + o.getStatus() + "，不能取消");
        }
        o.setStatus("已取消");
        o.setCancelReason(reason);
        o.setCancelledAt(cancelledAt);
        return repo.save(o);
    }
}

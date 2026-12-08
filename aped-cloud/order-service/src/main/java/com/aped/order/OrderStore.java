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

    public OrderStore(OrderRepository repo) {
        this.repo = repo;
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
     * 对应 helpers.js nextNo('SO','orders','order_no')：SO + yymmdd + 5 位流水（按当日已有单量续编）。
     * 计数从“数内存行”改成“数库里行”：先数当日前缀行数 +1，再逐一跳过已占用的单号（与原版同一规则）。
     * 调用方须在锁内先调本方法再调 save，保证并发下单不重号（与原版 synchronized 块同口径）。
     */
    public String nextOrderNo() {
        String base = "SO" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyMMdd"));
        long n = repo.countByOrderNoStartingWith(base) + 1;
        String no;
        while (true) {
            no = base + String.format("%05d", n);
            if (!repo.existsByOrderNo(no)) return no;
            n++;
        }
    }

    /** 回写订单状态（原版为直接 UPDATE，无订单状态机校验）；返回更新后的行，未找到返回 null。 */
    @Transactional
    public Order setStatus(long id, String status) {
        Order o = repo.findById(id).orElse(null);
        if (o == null) return null;
        o.setStatus(status);
        return repo.save(o);
    }

    /** 客户取消：状态改为“已取消”并写取消原因与时间；返回更新后的行，未找到返回 null。 */
    @Transactional
    public Order cancel(long id, String reason, String cancelledAt) {
        Order o = repo.findById(id).orElse(null);
        if (o == null) return null;
        o.setStatus("已取消");
        o.setCancelReason(reason);
        o.setCancelledAt(cancelledAt);
        return repo.save(o);
    }
}

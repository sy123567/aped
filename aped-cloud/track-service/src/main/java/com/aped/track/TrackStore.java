package com.aped.track;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 轨迹服务数据层（落库版，2026-12-08）：原内存 List + AtomicLong 改为 MySQL 库
 *（spring-boot-starter-data-jpa + MySQL，库 aped_track，重启不丢）。
 * 对外形态不变：ID 由库自增（重启后继续递增，不再从 1 重排）；查询按 id 升序（插入序，
 * 对应原版 ORDER BY id）；waybill_no 缺省存空串、order_no 可空；createdAt 仍为
 * "yyyy-MM-dd HH:mm:ss" 字符串。events 表无种子行，启动时不播种。
 * 10 处事件写入点（下单受理/取消、揽收分配/回滚/揽收点/中转节点/目的网点/收件地址、
 * 派送异常、异常登记/关闭、理赔受理/驳回/赔付）仍经 POST /internal/events 写到这里，
 * 一字不动；best-effort 口径在调用方，本服务只负责落库。
 */
@Component
public class TrackStore {

    static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    static String now() {
        return LocalDateTime.now().format(FMT);
    }

    /** 对应原版 events 表一行（对外 DTO，TrackJson 按此拼 JSON）。 */
    static final class EventRow {
        long id;
        String waybillNo;   // 原版 event() 以 waybill_no ?? '' 落库
        String orderNo;     // 可空（运单维度事件无订单号）
        String node;
        String descText;
        String createdAt;
    }

    private final EventRepository repo;

    public TrackStore(EventRepository repo) {
        this.repo = repo;
    }

    /** 保留：控制器仍用它同步写入段（与内存版调用形态一致，JPA 写本身是事务的）。 */
    static final Object lock = new Object();

    @Transactional
    EventRow addEvent(String waybillNo, String orderNo, String node, String descText) {
        return addEvent(waybillNo, orderNo, node, descText, null);
    }

    EventRow addEvent(String waybillNo, String orderNo, String node, String descText, String eventId) {
        Event e = new Event();
        e.setWaybillNo(waybillNo == null ? "" : waybillNo);
        e.setOrderNo(orderNo);
        e.setNode(node);
        e.setDescText(descText);
        e.setCreatedAt(now());
        e.setEventId(eventId);
        e = repo.save(e);
        return toRow(e);
    }

    /**
     * 按运单号或订单号取事件（id 升序）。与原版内存版的命中口径一致：
     * 参数为 null 时该条件不命中；两参数都为 null 时返回空列表。
     * 空串参数按原版 equals 语义匹配（waybill_no 缺省就是空串）。
     */
    List<EventRow> findByWaybillOrOrder(String waybillNo, String orderNo) {
        List<Event> found;
        if (waybillNo != null && orderNo != null) {
            found = repo.findByWaybillNoOrOrderNoOrderByIdAsc(waybillNo, orderNo);
        } else if (waybillNo != null) {
            found = repo.findByWaybillNoOrderByIdAsc(waybillNo);
        } else if (orderNo != null) {
            found = repo.findByOrderNoOrderByIdAsc(orderNo);
        } else {
            return List.of();
        }
        List<EventRow> out = new ArrayList<>(found.size());
        for (Event e : found) {
            out.add(toRow(e));
        }
        return out;
    }

    private static EventRow toRow(Event e) {
        EventRow r = new EventRow();
        r.id = e.getId();
        r.waybillNo = e.getWaybillNo();
        r.orderNo = e.getOrderNo();
        r.node = e.getNode();
        r.descText = e.getDescText();
        r.createdAt = e.getCreatedAt();
        return r;
    }
}

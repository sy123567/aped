package com.aped.order;

import com.aped.common.outbox.OutboxWriter;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 下单落库事务：先确认仍持有 owner_token，再插入订单并把幂等标成 DONE。
 * 轨迹 / 通知写入同一事务的 outbox，提交后由 publisher 投递。
 */
@Service
public class OrderPlaceTx {

    private final OrderRepository orders;
    private final OrderIdempotencyService idempotency;
    private final OutboxWriter outbox;

    public OrderPlaceTx(OrderRepository orders, OrderIdempotencyService idempotency,
                        ObjectProvider<OutboxWriter> outbox) {
        this.orders = orders;
        this.idempotency = idempotency;
        this.outbox = outbox.getIfAvailable();
    }

    @Transactional
    public Map<String, Object> save(Order entity, String idemUserId, String endpoint, String idemKey, String ownerToken,
                                    Map<String, Object> quoteFields) {
        if (idemUserId != null && idemKey != null) {
            idempotency.assertOwner(idemUserId, endpoint, idemKey, ownerToken);
        }
        Order saved = orders.save(entity);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("id", saved.getId());
        data.put("order_no", saved.getOrderNo());
        data.put("est_fee", quoteFields.get("est_fee"));
        data.put("est_detail", quoteFields.get("est_detail"));
        data.put("zone", quoteFields.get("zone"));
        data.put("zone_label", quoteFields.get("zone_label"));
        data.put("items", quoteFields.get("items"));
        data.put("area_note", quoteFields.get("area_note"));
        if (idemUserId != null && idemKey != null) {
            idempotency.completeOwned(idemUserId, endpoint, idemKey, ownerToken, saved.getId(), data);
        }
        if (outbox != null) {
            String desc = quoteFields.get("event_desc") == null ? "" : String.valueOf(quoteFields.get("event_desc"));
            outbox.enqueueTrack("", saved.getOrderNo(), "下单受理", desc);
            String recipient = saved.getCustomerId() == null ? null : "customer:" + saved.getCustomerId();
            outbox.enqueueNotify("order_created", saved.getOrderNo(),
                    "新订单 " + saved.getOrderNo() + " 已受理，等待派单", recipient);
        }
        return data;
    }
}

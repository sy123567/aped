package com.aped.order;

import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 下单落库事务：先确认仍持有 owner_token，再插入订单并把幂等标成 DONE。
 * 令牌已失效则整单回滚，避免迟到请求覆盖接管者的结果。
 */
@Service
public class OrderPlaceTx {

    private final OrderRepository orders;
    private final OrderIdempotencyService idempotency;

    public OrderPlaceTx(OrderRepository orders, OrderIdempotencyService idempotency) {
        this.orders = orders;
        this.idempotency = idempotency;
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
        return data;
    }
}

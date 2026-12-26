package com.aped.billing;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 运单按订单幂等创建。插入放在独立事务里：唯一约束冲突会回滚该事务，
 * 再在新事务中读取已有运单，避免外层事务被标成 rollback-only 后提交变成 500。
 */
@Service
public class WaybillCreateTx {

    private final BillingStore store;

    public WaybillCreateTx(BillingStore store) {
        this.store = store;
    }

    @Transactional(readOnly = true)
    public Waybill findByOrderId(Long orderId) {
        return store.waybillByOrderId(orderId);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Waybill insert(Waybill waybill) {
        return store.saveWaybill(waybill);
    }

    public Waybill insertOrGetExisting(Waybill waybill) {
        try {
            return insert(waybill);
        } catch (DataIntegrityViolationException e) {
            Waybill raced = waybill.orderId == null ? null : findByOrderId(waybill.orderId);
            if (raced != null) return raced;
            throw e;
        }
    }
}

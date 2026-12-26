package com.aped.task;

import java.util.List;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 任务写路径：同一事务内 FOR UPDATE 锁行，锁内重校验状态机后再改。
 * 同一订单 / 运单的有效任务再靠唯一约束挡住并发插入。
 */
@Service
public class TaskWriteTx {

    public static final class Conflict extends RuntimeException {
        public Conflict(String message) {
            super(message);
        }
    }

    private final TaskStore store;

    public TaskWriteTx(TaskStore store) {
        this.store = store;
    }

    @Transactional
    public PickupTask assignPickup(long orderId, long courierId) {
        for (PickupTask existing : store.lockPickupsByOrder(orderId)) {
            if (!"已回滚".equals(existing.getStatus())) {
                throw new Conflict("该订单已有有效揽收任务");
            }
        }
        PickupTask t = new PickupTask();
        t.setOrderId(orderId);
        t.setCourierId(courierId);
        t.setStatus("待接单");
        t.setAssignedAt(TaskStore.now());
        try {
            return store.savePickup(t);
        } catch (DataIntegrityViolationException | org.springframework.dao.CannotAcquireLockException e) {
            throw new Conflict("该订单已有有效揽收任务");
        }
    }

    @Transactional
    public PickupTask acceptPickup(long id) {
        PickupTask t = store.lockPickup(id);
        if (t == null) return null;
        if (!"待接单".equals(t.getStatus())) {
            throw new Conflict("任务状态为「" + t.getStatus() + "」，不能接单");
        }
        t.setStatus("已接单");
        t.setAcceptedAt(TaskStore.now());
        return store.savePickup(t);
    }

    @Transactional
    public PickupTask rollbackPickup(long id, String reason) {
        PickupTask t = store.lockPickup(id);
        if (t == null) return null;
        if (!"待接单".equals(t.getStatus())) {
            throw new Conflict("任务状态为「" + t.getStatus() + "」，不能回滚");
        }
        t.setStatus("已回滚");
        t.setRollbackReason(reason);
        return store.savePickup(t);
    }

    public record ClaimedPickup(PickupTask task, String previousStatus) {}

    /** 锁内确认可揽收并占成已揽收，之后才允许创建运单。 */
    @Transactional
    public ClaimedPickup claimPickup(long id) {
        PickupTask t = store.lockPickup(id);
        if (t == null) return null;
        if ("已揽收".equals(t.getStatus())) {
            throw new Conflict("该任务已揽收");
        }
        if (!"已接单".equals(t.getStatus()) && !"待接单".equals(t.getStatus())) {
            throw new Conflict("任务状态为「" + t.getStatus() + "」，不能揽收");
        }
        String previous = t.getStatus();
        t.setStatus("已揽收");
        return new ClaimedPickup(store.savePickup(t), previous);
    }

    /** 运单创建失败时把本请求占住的已揽收回退，便于重试。 */
    @Transactional
    public void revertPickup(long id, String previousStatus) {
        PickupTask t = store.lockPickup(id);
        if (t == null || !"已揽收".equals(t.getStatus())) return;
        t.setStatus(previousStatus);
        store.savePickup(t);
    }

    @Transactional
    public PickupTask markPickedUp(long id) {
        ClaimedPickup claimed = claimPickup(id);
        return claimed == null ? null : claimed.task();
    }

    @Transactional
    public int rollbackPendingByOrder(long orderId, String reason) {
        int rolled = 0;
        for (PickupTask t : store.lockPickupsByOrder(orderId)) {
            if ("待接单".equals(t.getStatus())) {
                t.setStatus("已回滚");
                t.setRollbackReason(reason);
                store.savePickup(t);
                rolled++;
            }
        }
        return rolled;
    }

    @Transactional
    public DeliveryTask assignDelivery(String waybillNo, long courierId, String receiver, String addr) {
        for (DeliveryTask existing : store.lockDeliveriesByWaybill(waybillNo)) {
            if (!"派送异常".equals(existing.getStatus())) {
                throw new Conflict("该运单已有有效派件任务");
            }
        }
        DeliveryTask t = new DeliveryTask();
        t.setWaybillNo(waybillNo);
        t.setCourierId(courierId);
        t.setReceiver(receiver);
        t.setAddr(addr);
        t.setStatus("待派送");
        try {
            return store.saveDelivery(t);
        } catch (DataIntegrityViolationException | org.springframework.dao.CannotAcquireLockException e) {
            throw new Conflict("该运单已有有效派件任务");
        }
    }

    @Transactional
    public DeliveryTask signDelivery(long id, String signer, String signWay, String signedAt) {
        DeliveryTask t = store.lockDelivery(id);
        if (t == null) return null;
        if ("已签收".equals(t.getStatus())) {
            throw new Conflict("该任务已签收");
        }
        if (!"待派送".equals(t.getStatus()) && !"派送中".equals(t.getStatus())) {
            throw new Conflict("任务状态为「" + t.getStatus() + "」，不能签收");
        }
        t.setStatus("已签收");
        t.setSigner(signer);
        t.setSignWay(signWay);
        t.setSignedAt(signedAt);
        return store.saveDelivery(t);
    }

    @Transactional
    public DeliveryTask failDelivery(long id) {
        DeliveryTask t = store.lockDelivery(id);
        if (t == null) return null;
        if ("已签收".equals(t.getStatus()) || "派送异常".equals(t.getStatus())) {
            throw new Conflict("任务状态为「" + t.getStatus() + "」，不能再登记派送异常");
        }
        t.setStatus("派送异常");
        return store.saveDelivery(t);
    }

    public PickupTask pickup(long id) {
        return store.pickupById(id);
    }

    public DeliveryTask delivery(long id) {
        return store.deliveryById(id);
    }

    public List<PickupTask> pickupsOf(long orderId) {
        return store.lockPickupsByOrder(orderId);
    }
}

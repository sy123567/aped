package com.aped.task;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * 揽收任务（落库版，2026-12-08）。表结构按 db.js 的 pickup_tasks
 *（含后加列 rollback_reason）。status：待接单/已接单/已揽收/已回滚。
 * 时间字段沿用 "yyyy-MM-dd HH:mm:ss" 字符串（JSON 形态与原版一致）。
 */
@Entity
@Table(name = "pickup_tasks")
public class PickupTask {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private long id;

    @Column(name = "order_id")
    private long orderId;

    @Column(name = "courier_id")
    private Long courierId;

    private String status = "待接单";

    @Column(name = "assigned_at")
    private String assignedAt;

    @Column(name = "accepted_at")
    private String acceptedAt;

    @Column(name = "rollback_reason")
    private String rollbackReason;

    public long getId() {
        return id;
    }

    public void setId(long id) {
        this.id = id;
    }

    public long getOrderId() {
        return orderId;
    }

    public void setOrderId(long orderId) {
        this.orderId = orderId;
    }

    public Long getCourierId() {
        return courierId;
    }

    public void setCourierId(Long courierId) {
        this.courierId = courierId;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getAssignedAt() {
        return assignedAt;
    }

    public void setAssignedAt(String assignedAt) {
        this.assignedAt = assignedAt;
    }

    public String getAcceptedAt() {
        return acceptedAt;
    }

    public void setAcceptedAt(String acceptedAt) {
        this.acceptedAt = acceptedAt;
    }

    public String getRollbackReason() {
        return rollbackReason;
    }

    public void setRollbackReason(String rollbackReason) {
        this.rollbackReason = rollbackReason;
    }
}

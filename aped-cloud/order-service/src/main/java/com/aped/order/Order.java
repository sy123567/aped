package com.aped.order;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * 订单记录（落库版，2026-12-08）。表结构按原版 db.js 的 orders 表翻译
 *（含追加列 est_fee / area_note / cancel_reason / cancelled_at）；
 * created_at / cancelled_at 沿用 "yyyy-MM-dd HH:mm:ss" 字符串（与原内存版 JSON 形态一致，不改契约）。
 * 订单无种子行（db.js 里 orders 表只有建表），启动时不播种。
 */
@Entity
@Table(name = "orders")
public class Order {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private long id;

    /** 业务单号：SO + yymmdd + 8 位流水（旧数据可能仍是 5 位），唯一 */
    @Column(name = "order_no", unique = true)
    private String orderNo;

    @Column(name = "customer_id")
    private Long customerId;

    private String sender;

    @Column(name = "recv_name")
    private String recvName;

    @Column(name = "recv_phone")
    private String recvPhone;

    @Column(name = "recv_addr")
    private String recvAddr;

    private String category;

    /** 预估重量（kg）；未填为 null。库里存 REAL，返回时整数还原为长整型（与原版 JSON 形态一致）。 */
    private Double weight;

    /** 上门取件时段 */
    private String slot;

    /** 待派单/待揽收/已揽收/已取消 */
    private String status;

    @Column(name = "created_at")
    private String createdAt;

    /** 预估运费（rate-service 试算 total） */
    @Column(name = "est_fee")
    private Double estFee;

    @Column(name = "area_note")
    private String areaNote;

    @Column(name = "cancel_reason")
    private String cancelReason;

    @Column(name = "cancelled_at")
    private String cancelledAt;

    public long getId() {
        return id;
    }

    public void setId(long id) {
        this.id = id;
    }

    public String getOrderNo() {
        return orderNo;
    }

    public void setOrderNo(String orderNo) {
        this.orderNo = orderNo;
    }

    public Long getCustomerId() {
        return customerId;
    }

    public void setCustomerId(Long customerId) {
        this.customerId = customerId;
    }

    public String getSender() {
        return sender;
    }

    public void setSender(String sender) {
        this.sender = sender;
    }

    public String getRecvName() {
        return recvName;
    }

    public void setRecvName(String recvName) {
        this.recvName = recvName;
    }

    public String getRecvPhone() {
        return recvPhone;
    }

    public void setRecvPhone(String recvPhone) {
        this.recvPhone = recvPhone;
    }

    public String getRecvAddr() {
        return recvAddr;
    }

    public void setRecvAddr(String recvAddr) {
        this.recvAddr = recvAddr;
    }

    public String getCategory() {
        return category;
    }

    public void setCategory(String category) {
        this.category = category;
    }

    public Double getWeight() {
        return weight;
    }

    public void setWeight(Double weight) {
        this.weight = weight;
    }

    public String getSlot() {
        return slot;
    }

    public void setSlot(String slot) {
        this.slot = slot;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(String createdAt) {
        this.createdAt = createdAt;
    }

    public Double getEstFee() {
        return estFee;
    }

    public void setEstFee(Double estFee) {
        this.estFee = estFee;
    }

    public String getAreaNote() {
        return areaNote;
    }

    public void setAreaNote(String areaNote) {
        this.areaNote = areaNote;
    }

    public String getCancelReason() {
        return cancelReason;
    }

    public void setCancelReason(String cancelReason) {
        this.cancelReason = cancelReason;
    }

    public String getCancelledAt() {
        return cancelledAt;
    }

    public void setCancelledAt(String cancelledAt) {
        this.cancelledAt = cancelledAt;
    }
}

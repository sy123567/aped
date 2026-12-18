package com.aped.exception;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * 本服务本地轨迹事件日志（落库版，2026-12-08）。对应原版 db.js 的 events 表一行
 *（waybill_no/order_no/node/desc_text/created_at），只承载异常/理赔流程写出的事件
 *（异常登记/异常关闭/理赔受理/理赔驳回/理赔赔付）。
 * 全量轨迹归 track-service 统一持有；本表仅作 track 不可用时详情与安检兜底的降级读源，
 * 与批次 5 口径一致。events 表的归属仍是 track-service，本服务不写其他环节的事件。
 */
@Entity
@Table(name = "events")
public class ExceptionEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private long id;

    @Column(name = "waybill_no")
    private String waybillNo;

    @Column(name = "order_no")
    private String orderNo;

    private String node;

    @Column(name = "desc_text")
    private String descText;

    @Column(name = "created_at")
    private String createdAt;

    public long getId() {
        return id;
    }

    public void setId(long id) {
        this.id = id;
    }

    public String getWaybillNo() {
        return waybillNo;
    }

    public void setWaybillNo(String waybillNo) {
        this.waybillNo = waybillNo;
    }

    public String getOrderNo() {
        return orderNo;
    }

    public void setOrderNo(String orderNo) {
        this.orderNo = orderNo;
    }

    public String getNode() {
        return node;
    }

    public void setNode(String node) {
        this.node = node;
    }

    public String getDescText() {
        return descText;
    }

    public void setDescText(String descText) {
        this.descText = descText;
    }

    public String getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(String createdAt) {
        this.createdAt = createdAt;
    }
}

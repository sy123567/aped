package com.aped.track;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * 轨迹事件（落库版，2026-12-08）。表结构按原版 db.js 的 events 表翻译：
 * id 自增，waybill_no/order_no/node/desc_text/created_at 均为 TEXT；
 * createdAt 沿用 "yyyy-MM-dd HH:mm:ss" 字符串（与原内存版 JSON 形态一致，不改契约）。
 * 本表无种子行（db.js 里 events 只有建表，无 INSERT），启动时不播种。
 */
@Entity
@Table(name = "events")
public class Event {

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

    /** 消费幂等键；HTTP 内部写入可为空。 */
    @Column(name = "event_id", unique = true)
    private String eventId;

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

    public String getEventId() {
        return eventId;
    }

    public void setEventId(String eventId) {
        this.eventId = eventId;
    }
}

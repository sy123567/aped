package com.aped.notify;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * 通知记录（落库版，2026-12-08）。原 Node 版无此模块，表结构按 NotifyStore 的内存字段建；
 * createdAt 沿用 "yyyy-MM-dd HH:mm:ss" 字符串（与原内存版 JSON 形态一致，不改契约）。
 */
@Entity
@Table(name = "notifications")
public class Notice {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private long id;

    /** 事件类型：order_created / waybill_signed / claim_paid 等 */
    private String type;

    /** 关联单号（订单号/运单号/理赔单号） */
    @Column(name = "ref_no")
    private String refNo;

    /** 通知文案 */
    private String content;

    /** 接收方标识（可空，如客户号/角色） */
    private String recipient;

    @Column(name = "created_at")
    private String createdAt;

    @Column(name = "is_read")
    private boolean read;

    @Column(name = "event_id", unique = true)
    private String eventId;

    public long getId() {
        return id;
    }

    public void setId(long id) {
        this.id = id;
    }

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public String getRefNo() {
        return refNo;
    }

    public void setRefNo(String refNo) {
        this.refNo = refNo;
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }

    public String getRecipient() {
        return recipient;
    }

    public void setRecipient(String recipient) {
        this.recipient = recipient;
    }

    public String getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(String createdAt) {
        this.createdAt = createdAt;
    }

    public boolean isRead() {
        return read;
    }

    public void setRead(boolean read) {
        this.read = read;
    }

    public String getEventId() {
        return eventId;
    }

    public void setEventId(String eventId) {
        this.eventId = eventId;
    }
}

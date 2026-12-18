package com.aped.exception;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * 异常单（落库版，2026-12-08）。表结构按原版 db.js 的 exceptions 表翻译：
 * id/waybill_no/type/photos/desc_text/status/created_at，另加迁移追加的 closed_at/severity。
 * 时间字段沿用 "yyyy-MM-dd HH:mm:ss" 字符串（与原版 JSON 形态一致，不改契约）。
 * 种子：db.js 里 exceptions 表无种子行，表空时不播种。
 */
@Entity
@Table(name = "exceptions")
public class ExceptionRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private long id;

    @Column(name = "waybill_no")
    private String waybillNo;

    /** 拒收/破损/丢失 */
    private String type;

    private String photos;

    @Column(name = "desc_text")
    private String descText;

    /** 待处理/待审批/已理赔/已关闭 */
    private String status;

    @Column(name = "created_at")
    private String createdAt;

    @Column(name = "closed_at")
    private String closedAt;

    /** 原版列默认 '中度' */
    private String severity;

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

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public String getPhotos() {
        return photos;
    }

    public void setPhotos(String photos) {
        this.photos = photos;
    }

    public String getDescText() {
        return descText;
    }

    public void setDescText(String descText) {
        this.descText = descText;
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

    public String getClosedAt() {
        return closedAt;
    }

    public void setClosedAt(String closedAt) {
        this.closedAt = closedAt;
    }

    public String getSeverity() {
        return severity;
    }

    public void setSeverity(String severity) {
        this.severity = severity;
    }
}

package com.aped.claim;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * 理赔单记录（落库版，2026-12-08）。表结构按原版 db.js 的 claims 表
 *（id/exception_id/amount/rule/status/approved_by/paid_at + 迁移追加的 evidence 列）；
 * paidAt 沿用 "yyyy-MM-dd HH:mm:ss" 字符串（与原内存版 JSON 形态一致，不改契约）。
 */
@Entity
@Table(name = "claims")
public class Claim {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private long id;

    @Column(name = "exception_id")
    private long exceptionId;

    private double amount;

    private String rule;

    /** 待审批/已驳回/已赔付（原版另有已通过，未在本服务出现） */
    private String status;

    @Column(name = "approved_by")
    private String approvedBy;

    @Column(name = "paid_at")
    private String paidAt;

    /** 证据（照片等，原版迁移追加列） */
    private String evidence;

    /** 待审批/已赔付时等于 exception_id，驳回后置空；唯一约束防止同一异常并发开两张有效理赔单。 */
    @Column(name = "active_exception_id", unique = true)
    private Long activeExceptionId;

    public long getId() {
        return id;
    }

    public void setId(long id) {
        this.id = id;
    }

    public long getExceptionId() {
        return exceptionId;
    }

    public void setExceptionId(long exceptionId) {
        this.exceptionId = exceptionId;
    }

    public double getAmount() {
        return amount;
    }

    public void setAmount(double amount) {
        this.amount = amount;
    }

    public String getRule() {
        return rule;
    }

    public void setRule(String rule) {
        this.rule = rule;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getApprovedBy() {
        return approvedBy;
    }

    public void setApprovedBy(String approvedBy) {
        this.approvedBy = approvedBy;
    }

    public String getPaidAt() {
        return paidAt;
    }

    public void setPaidAt(String paidAt) {
        this.paidAt = paidAt;
    }

    public String getEvidence() {
        return evidence;
    }

    public void setEvidence(String evidence) {
        this.evidence = evidence;
    }

    public Long getActiveExceptionId() {
        return activeExceptionId;
    }

    public void setActiveExceptionId(Long activeExceptionId) {
        this.activeExceptionId = activeExceptionId;
    }
}

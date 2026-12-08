package com.aped.billing;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * 回款核销流水（落库版，2026-12-08）。表结构按原版 db.js 的 receipts 表建；
 * 只存归属账单的 bill_id（不建 JPA 关联，查询按 bill_id 查，与内存版
 * receiptsOf(billId) 口径一致）。种子：db.js 里无种子行。
 */
@Entity
@Table(name = "receipts")
public class Receipt {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    long id;

    @Column(name = "bill_id")
    long billId;

    double amount;

    @Column(name = "paid_at")
    String paidAt;

    String voucher;

    String operator;
}

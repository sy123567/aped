package com.aped.billing;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * 月结账单（落库版，2026-12-08）。表结构按原版 db.js 的 bills 表建（含 addCol 补的
 * paid_amount / receipt_count）；createdAt 沿用 "yyyy-MM-dd HH:mm:ss" 字符串，
 * JSON 形态与内存版一致。种子：db.js 里 bills 表无种子行，表空也不播种。
 */
@Entity
@Table(name = "bills")
public class Bill {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    long id;

    @Column(name = "bill_no", unique = true)
    String billNo;

    @Column(name = "customer_id")
    long customerId;

    String period;

    double amount;

    @Column(name = "item_count")
    int itemCount;

    String status;

    @Column(name = "created_at")
    String createdAt;

    @Column(name = "paid_amount")
    double paidAmount;

    @Column(name = "receipt_count")
    int receiptCount;
}

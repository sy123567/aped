package com.aped.billing;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * 月结账单明细（运单级，落库版，2026-12-08）。表结构按原版 db.js 的 bill_items 表建；
 * 只存归属账单的 bill_id（外键关系不建 JPA 关联，沿用原版整数 bill_id 列，查询按
 * bill_id 查，与内存版 itemsOf(billId) 口径一致）。种子：db.js 里无种子行。
 */
@Entity
@Table(name = "bill_items")
public class BillItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    long id;

    @Column(name = "bill_id")
    long billId;

    @Column(name = "waybill_no")
    String waybillNo;

    String product;

    double fee;

    @Column(name = "signed_at")
    String signedAt;

    /** 0 未冻结 / 1 已冻结 */
    int frozen;
}

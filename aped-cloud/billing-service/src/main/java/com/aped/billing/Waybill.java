package com.aped.billing;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;

/**
 * 运单计费快照（落库版，2026-12-08）。表结构按原版 db.js 的 waybills 表建（含 addCol 补的
 * promise_time / signed_at / fee_snapshot / dest_zone）。
 * 注意：db.js 的 waybills 原表没有 order_no / customer_id / sender / recv_name / recv_addr
 * 列（原版这些在 orders 表上）；微服务版快照自批次 1/2 起就把它们冗余在运单行里——
 * 出账按 customer_id 汇总、waybillJson 输出 order_no/sender/recv_name/recv_addr——
 * 故实体里作为快照列保留，行为与内存版一字不变。
 * fee_snapshot 是 JSON 文本，用 CLOB 存（VARCHAR(255) 会截断）。
 * 种子：db.js 里 waybills 表无种子行，表空也不播种。
 */
@Entity
@Table(name = "waybills")
public class Waybill {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    long id;

    @Column(name = "waybill_no", unique = true)
    String waybillNo;

    @Column(name = "order_id")
    Long orderId;

    @Column(name = "order_no")
    String orderNo;

    @Column(name = "customer_id")
    Long customerId;

    String sender;

    @Column(name = "recv_name")
    String recvName;

    @Column(name = "recv_addr")
    String recvAddr;

    String product;

    @Column(name = "first_kg")
    double firstKg;

    @Column(name = "first_price")
    double firstPrice;

    @Column(name = "cont_price")
    double contPrice;

    @Column(name = "vol_divisor")
    double volDivisor;

    double insured;

    double fee;

    @Column(name = "fee_detail")
    String feeDetail;

    String status;

    @Column(name = "created_at")
    String createdAt;

    @Column(name = "promise_time")
    String promiseTime;

    @Column(name = "signed_at")
    String signedAt;

    @Lob
    @Column(name = "fee_snapshot", columnDefinition = "LONGTEXT")
    String feeSnapshot;

    @Column(name = "dest_zone")
    String destZone;
}

package com.aped.rate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * 计费规则（落库版，2026-12-08）。表结构按原版 db.js 的 pricing_rules 表翻译：
 * key 为主键；key/value 都是 MySQL 保留字，列名用反引号引起来，Hibernate 会按方言加引号。
 */
@Entity
@Table(name = "pricing_rules")
public class PricingRule {

    @Id
    @Column(name = "`key`")
    private String key;

    @Column(name = "`value`")
    private double value;

    private String unit;

    private String note;

    public PricingRule() {
    }

    public PricingRule(String key, double value, String unit, String note) {
        this.key = key;
        this.value = value;
        this.unit = unit;
        this.note = note;
    }

    public String getKey() {
        return key;
    }

    public void setKey(String key) {
        this.key = key;
    }

    public double getValue() {
        return value;
    }

    public void setValue(double value) {
        this.value = value;
    }

    public String getUnit() {
        return unit;
    }

    public void setUnit(String unit) {
        this.unit = unit;
    }

    public String getNote() {
        return note;
    }

    public void setNote(String note) {
        this.note = note;
    }
}

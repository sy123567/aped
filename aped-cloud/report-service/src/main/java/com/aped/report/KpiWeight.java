package com.aped.report;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * 绩效指标权重（落库版，2026-12-08）。表结构按原版 db.js 的 kpi_weights：
 * metric TEXT PRIMARY KEY, label TEXT, weight REAL, direction INTEGER, note TEXT。
 * metric 即主键（原表无自增 id，故不用 @GeneratedValue）。
 */
@Entity
@Table(name = "kpi_weights")
public class KpiWeight {

    @Id
    private String metric;

    private String label;

    private double weight;

    private int direction;

    private String note;

    protected KpiWeight() {
    }

    public KpiWeight(String metric, String label, double weight, int direction, String note) {
        this.metric = metric;
        this.label = label;
        this.weight = weight;
        this.direction = direction;
        this.note = note;
    }

    public String getMetric() {
        return metric;
    }

    public void setMetric(String metric) {
        this.metric = metric;
    }

    public String getLabel() {
        return label;
    }

    public void setLabel(String label) {
        this.label = label;
    }

    public double getWeight() {
        return weight;
    }

    public void setWeight(double weight) {
        this.weight = weight;
    }

    public int getDirection() {
        return direction;
    }

    public void setDirection(int direction) {
        this.direction = direction;
    }

    public String getNote() {
        return note;
    }

    public void setNote(String note) {
        this.note = note;
    }
}

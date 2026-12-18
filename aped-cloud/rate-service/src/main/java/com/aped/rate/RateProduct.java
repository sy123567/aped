package com.aped.rate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * 运价卡（落库版，2026-12-08）。表结构按原版 db.js 的 products 表翻译：
 * code 为主键；vol_divisor 在原表为 INTEGER，引擎里按 double 用，故此处也用 double。
 */
@Entity
@Table(name = "products")
public class RateProduct {

    @Id
    private String code;

    private String name;

    private double coef;

    @Column(name = "promise_hours")
    private int promiseHours;

    @Column(name = "first_kg")
    private double firstKg;

    @Column(name = "first_price")
    private double firstPrice;

    @Column(name = "cont_price")
    private double contPrice;

    @Column(name = "vol_divisor")
    private double volDivisor;

    private int sort;

    private int active;

    public RateProduct() {
    }

    public RateProduct(String code, String name, double coef, int promiseHours,
                       double firstKg, double firstPrice, double contPrice,
                       double volDivisor, int sort, int active) {
        this.code = code;
        this.name = name;
        this.coef = coef;
        this.promiseHours = promiseHours;
        this.firstKg = firstKg;
        this.firstPrice = firstPrice;
        this.contPrice = contPrice;
        this.volDivisor = volDivisor;
        this.sort = sort;
        this.active = active;
    }

    public String getCode() {
        return code;
    }

    public void setCode(String code) {
        this.code = code;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public double getCoef() {
        return coef;
    }

    public void setCoef(double coef) {
        this.coef = coef;
    }

    public int getPromiseHours() {
        return promiseHours;
    }

    public void setPromiseHours(int promiseHours) {
        this.promiseHours = promiseHours;
    }

    public double getFirstKg() {
        return firstKg;
    }

    public void setFirstKg(double firstKg) {
        this.firstKg = firstKg;
    }

    public double getFirstPrice() {
        return firstPrice;
    }

    public void setFirstPrice(double firstPrice) {
        this.firstPrice = firstPrice;
    }

    public double getContPrice() {
        return contPrice;
    }

    public void setContPrice(double contPrice) {
        this.contPrice = contPrice;
    }

    public double getVolDivisor() {
        return volDivisor;
    }

    public void setVolDivisor(double volDivisor) {
        this.volDivisor = volDivisor;
    }

    public int getSort() {
        return sort;
    }

    public void setSort(int sort) {
        this.sort = sort;
    }

    public int getActive() {
        return active;
    }

    public void setActive(int active) {
        this.active = active;
    }
}

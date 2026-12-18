package com.aped.dispatch;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * 航班主数据（落库版，2026-12-08）。表结构按 db.js 原样：
 * flights (flight_no TEXT PRIMARY KEY, dep TEXT, arr TEXT, etd TEXT, atd TEXT)，
 * etd/atd 是 "HH:mm" 字符串，不换类型。
 * 主键即业务键 flight_no（原版 TEXT PRIMARY KEY），不另设自增列。
 */
@Entity
@Table(name = "flights")
public class Flight {

    @Id
    @Column(name = "flight_no")
    private String flightNo;

    private String dep;

    private String arr;

    private String etd;

    private String atd;

    public String getFlightNo() {
        return flightNo;
    }

    public void setFlightNo(String flightNo) {
        this.flightNo = flightNo;
    }

    public String getDep() {
        return dep;
    }

    public void setDep(String dep) {
        this.dep = dep;
    }

    public String getArr() {
        return arr;
    }

    public void setArr(String arr) {
        this.arr = arr;
    }

    public String getEtd() {
        return etd;
    }

    public void setEtd(String etd) {
        this.etd = etd;
    }

    public String getAtd() {
        return atd;
    }

    public void setAtd(String atd) {
        this.atd = atd;
    }
}

package com.aped.task;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * 分拨枢纽（落库版，2026-12-08）。表结构按 db.js 的 routing_hubs：
 * code 为自然主键（三段码），coverage 为逗号分隔覆盖省份。
 * RoutingEngine 按 code 升序取枢纽（= 原版 getHubs 的 ORDER BY code）。
 */
@Entity
@Table(name = "routing_hubs")
public class RoutingHub {

    @Id
    private String code;

    private String name;

    /** air/land */
    private String type;

    private String province;

    private String city;

    /** 逗号分隔覆盖省份，如 "浙江,上海,江苏,安徽,江西,福建" */
    private String coverage;

    public RoutingHub() {
    }

    public RoutingHub(String code, String name, String type, String province, String city, String coverage) {
        this.code = code;
        this.name = name;
        this.type = type;
        this.province = province;
        this.city = city;
        this.coverage = coverage;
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

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public String getProvince() {
        return province;
    }

    public void setProvince(String province) {
        this.province = province;
    }

    public String getCity() {
        return city;
    }

    public void setCity(String city) {
        this.city = city;
    }

    public String getCoverage() {
        return coverage;
    }

    public void setCoverage(String coverage) {
        this.coverage = coverage;
    }
}

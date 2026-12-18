package com.aped.customer;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * 片区网格（落库版，2026-12-08）。表结构按原版 db.js grids 表翻译：
 * grid_code 是主键（TEXT PRIMARY KEY，无自增）；地址区县 → 网格码，分配规则靠它判同片区。
 * 本服务此前没有 grids 的任何代码（只有 dispatch-service 持一份同种子静态副本，
 * 按分工不碰其他服务，那份副本原样保留）；本次 grids 只落库 + 播种子，不新增接口。
 */
@Entity
@Table(name = "grids")
public class Grid {

    @Id
    @Column(name = "grid_code")
    private String gridCode;

    private String province;

    private String city;

    private String district;

    public String getGridCode() {
        return gridCode;
    }

    public void setGridCode(String gridCode) {
        this.gridCode = gridCode;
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

    public String getDistrict() {
        return district;
    }

    public void setDistrict(String district) {
        this.district = district;
    }
}

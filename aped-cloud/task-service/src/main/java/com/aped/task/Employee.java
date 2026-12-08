package com.aped.task;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * 员工（落库版，2026-12-08）。表结构按 db.js 的 employees（含后加列 grid_code）；
 * id 序与原版种子一致：S6001=1, K1001=2, K1002=3, D2001=4, C3001=5, F4001=6, O5001=7
 *（与 auth-service 账号种子的 employee_id 口径一致）。
 */
@Entity
@Table(name = "employees")
public class Employee {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private long id;

    @Column(unique = true)
    private String code;

    private String name;

    /** courier/dispatcher/claims/finance/ops/sorter */
    private String role;

    @Column(name = "grid_code")
    private String gridCode;

    public Employee() {
    }

    public Employee(String code, String name, String role, String gridCode) {
        this.code = code;
        this.name = name;
        this.role = role;
        this.gridCode = gridCode;
    }

    public long getId() {
        return id;
    }

    public void setId(long id) {
        this.id = id;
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

    public String getRole() {
        return role;
    }

    public void setRole(String role) {
        this.role = role;
    }

    public String getGridCode() {
        return gridCode;
    }

    public void setGridCode(String gridCode) {
        this.gridCode = gridCode;
    }
}

package com.aped.auth;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * 用户账号（落库版，2026-12-08）。表结构按原版 db.js 的 users 表：
 * id / username（唯一）/ pwd_hash / salt / role / employee_id / display_name /
 * active / created_at，另有 customer_id（db.js 后加列）。
 * password_version 是云端新增列（db.js 无）：改密 pwdv 机制要求口令版本重启后仍有效，
 * 否则改密后重启旧 token 会复活；只存版本号，不影响任何接口返回。
 * 密码仍为 PBKDF2 加盐哈希（见 UserStore.User），绝不存明文。
 */
@Entity
@Table(name = "users")
public class UserRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private long id;

    @Column(unique = true, nullable = false)
    private String username;

    @Column(name = "pwd_hash")
    private String pwdHash;

    private String salt;

    @Column(nullable = false)
    private String role;

    @Column(name = "employee_id")
    private Long employeeId;

    @Column(name = "customer_id")
    private Long customerId;

    @Column(name = "display_name")
    private String displayName;

    private boolean active = true;

    @Column(name = "password_version")
    private int passwordVersion = 1;

    @Column(name = "created_at")
    private String createdAt;

    public long getId() {
        return id;
    }

    public void setId(long id) {
        this.id = id;
    }

    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
    }

    public String getPwdHash() {
        return pwdHash;
    }

    public void setPwdHash(String pwdHash) {
        this.pwdHash = pwdHash;
    }

    public String getSalt() {
        return salt;
    }

    public void setSalt(String salt) {
        this.salt = salt;
    }

    public String getRole() {
        return role;
    }

    public void setRole(String role) {
        this.role = role;
    }

    public Long getEmployeeId() {
        return employeeId;
    }

    public void setEmployeeId(Long employeeId) {
        this.employeeId = employeeId;
    }

    public Long getCustomerId() {
        return customerId;
    }

    public void setCustomerId(Long customerId) {
        this.customerId = customerId;
    }

    public String getDisplayName() {
        return displayName;
    }

    public void setDisplayName(String displayName) {
        this.displayName = displayName;
    }

    public boolean isActive() {
        return active;
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    public int getPasswordVersion() {
        return passwordVersion;
    }

    public void setPasswordVersion(int passwordVersion) {
        this.passwordVersion = passwordVersion;
    }

    public String getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(String createdAt) {
        this.createdAt = createdAt;
    }
}

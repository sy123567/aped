package com.aped.order;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

/**
 * 下单幂等记录：同一 JWT uid + 同一接口 + 同一 Idempotency-Key 只对应一次成功调用。
 * owner_token / generation 用于超时接管后作废仍在飞行中的旧请求。
 */
@Entity
@Table(name = "order_idempotency", uniqueConstraints = {
        @UniqueConstraint(name = "uk_order_idem_user_ep_key", columnNames = {"user_id", "endpoint", "idem_key"})
})
public class OrderIdempotency {

    /** 当前接入幂等的下单接口范围。 */
    public static final String ENDPOINT_CREATE_ORDER = "POST /orders";

    public static final String PROCESSING = "PROCESSING";
    public static final String DONE = "DONE";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private long id;

    @Column(name = "user_id", nullable = false, length = 64)
    private String userId;

    /** 接口范围，例如 POST /orders；同一键在不同接口互不影响。 */
    @Column(name = "endpoint", nullable = false, length = 64,
            columnDefinition = "varchar(64) not null default 'POST /orders'")
    private String endpoint = ENDPOINT_CREATE_ORDER;

    @Column(name = "idem_key", nullable = false, length = 128)
    private String idemKey;

    @Column(name = "request_hash", nullable = false, length = 64)
    private String requestHash;

    @Column(nullable = false, length = 16)
    private String status;

    @Column(name = "response_json", columnDefinition = "TEXT")
    private String responseJson;

    /** 与订单同一事务写入；有值说明订单已落库，重试时必须回放，禁止再插一张。 */
    @Column(name = "order_id")
    private Long orderId;

    /** 当前合法处理者的一次性令牌；接管后更换，旧请求不得再落单。 */
    @Column(name = "owner_token", length = 64)
    private String ownerToken;

    @Column(name = "generation", nullable = false)
    private int generation = 1;

    @Column(name = "created_at_ms", nullable = false)
    private long createdAtMs;

    public long getId() {
        return id;
    }

    public String getUserId() {
        return userId;
    }

    public void setUserId(String userId) {
        this.userId = userId;
    }

    public String getEndpoint() {
        return endpoint;
    }

    public void setEndpoint(String endpoint) {
        this.endpoint = endpoint;
    }

    public String getIdemKey() {
        return idemKey;
    }

    public void setIdemKey(String idemKey) {
        this.idemKey = idemKey;
    }

    public String getRequestHash() {
        return requestHash;
    }

    public void setRequestHash(String requestHash) {
        this.requestHash = requestHash;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getResponseJson() {
        return responseJson;
    }

    public void setResponseJson(String responseJson) {
        this.responseJson = responseJson;
    }

    public Long getOrderId() {
        return orderId;
    }

    public void setOrderId(Long orderId) {
        this.orderId = orderId;
    }

    public String getOwnerToken() {
        return ownerToken;
    }

    public void setOwnerToken(String ownerToken) {
        this.ownerToken = ownerToken;
    }

    public int getGeneration() {
        return generation;
    }

    public void setGeneration(int generation) {
        this.generation = generation;
    }

    public long getCreatedAtMs() {
        return createdAtMs;
    }

    public void setCreatedAtMs(long createdAtMs) {
        this.createdAtMs = createdAtMs;
    }
}

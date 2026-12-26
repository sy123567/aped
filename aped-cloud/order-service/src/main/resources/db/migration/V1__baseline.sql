-- 与 Hibernate ddl-auto=update 既有表对齐；旧库 IF NOT EXISTS 跳过，新库直接建表。
CREATE TABLE IF NOT EXISTS orders (
    id BIGINT NOT NULL AUTO_INCREMENT,
    order_no VARCHAR(255) NULL,
    customer_id BIGINT NULL,
    sender VARCHAR(255) NULL,
    recv_name VARCHAR(255) NULL,
    recv_phone VARCHAR(255) NULL,
    recv_addr VARCHAR(255) NULL,
    category VARCHAR(255) NULL,
    weight DOUBLE NULL,
    slot VARCHAR(255) NULL,
    status VARCHAR(255) NULL,
    created_at VARCHAR(255) NULL,
    est_fee DOUBLE NULL,
    area_note VARCHAR(255) NULL,
    cancel_reason VARCHAR(255) NULL,
    cancelled_at VARCHAR(255) NULL,
    PRIMARY KEY (id),
    UNIQUE KEY UK_orders_order_no (order_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS order_idempotency (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id VARCHAR(64) NOT NULL,
    endpoint VARCHAR(64) NOT NULL DEFAULT 'POST /orders',
    idem_key VARCHAR(128) NOT NULL,
    request_hash VARCHAR(64) NOT NULL,
    status VARCHAR(16) NOT NULL,
    response_json TEXT NULL,
    order_id BIGINT NULL,
    owner_token VARCHAR(64) NULL,
    generation INT NOT NULL DEFAULT 1,
    created_at_ms BIGINT NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_order_idem_user_ep_key (user_id, endpoint, idem_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

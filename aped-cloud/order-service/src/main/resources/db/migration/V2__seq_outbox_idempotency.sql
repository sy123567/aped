-- 旧幂等表补 endpoint，并去掉仅 (user_id, idem_key) 的旧唯一索引。
SET @col_exists := (
    SELECT COUNT(*) FROM information_schema.columns
     WHERE table_schema = DATABASE() AND table_name = 'order_idempotency' AND column_name = 'endpoint'
);
SET @sql := IF(@col_exists = 0,
    'ALTER TABLE order_idempotency ADD COLUMN endpoint VARCHAR(64) NOT NULL DEFAULT ''POST /orders''',
    'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

UPDATE order_idempotency SET endpoint = 'POST /orders' WHERE endpoint IS NULL OR endpoint = '';

SET @idx_old := (
    SELECT COUNT(*) FROM information_schema.statistics
     WHERE table_schema = DATABASE() AND table_name = 'order_idempotency' AND index_name = 'uk_order_idem_user_key'
);
SET @sql := IF(@idx_old > 0, 'ALTER TABLE order_idempotency DROP INDEX uk_order_idem_user_key', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @idx_new := (
    SELECT COUNT(*) FROM information_schema.statistics
     WHERE table_schema = DATABASE() AND table_name = 'order_idempotency' AND index_name = 'uk_order_idem_user_ep_key'
);
SET @sql := IF(@idx_new = 0,
    'ALTER TABLE order_idempotency ADD UNIQUE KEY uk_order_idem_user_ep_key (user_id, endpoint, idem_key)',
    'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

CREATE TABLE IF NOT EXISTS order_no_seq (
    biz_date CHAR(6) NOT NULL,
    next_val BIGINT NOT NULL,
    PRIMARY KEY (biz_date)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 已有 8 位流水单号时，把号段推进到当日最大值，避免从 1 重发撞号。
INSERT INTO order_no_seq (biz_date, next_val)
SELECT SUBSTRING(order_no, 3, 6), MAX(CAST(SUBSTRING(order_no, 9) AS UNSIGNED))
  FROM orders
 WHERE order_no REGEXP '^SO[0-9]{14}$'
 GROUP BY SUBSTRING(order_no, 3, 6)
    ON DUPLICATE KEY UPDATE next_val = GREATEST(order_no_seq.next_val, VALUES(next_val));

CREATE TABLE IF NOT EXISTS outbox_event (
    id BIGINT NOT NULL AUTO_INCREMENT,
    event_id VARCHAR(64) NOT NULL,
    routing_key VARCHAR(64) NOT NULL,
    payload TEXT NOT NULL,
    status VARCHAR(16) NOT NULL,
    attempts INT NOT NULL DEFAULT 0,
    created_at_ms BIGINT NOT NULL,
    sent_at_ms BIGINT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_outbox_event_id (event_id),
    KEY idx_outbox_status_id (status, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

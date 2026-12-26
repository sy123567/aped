SET @idx := (
    SELECT COUNT(*) FROM information_schema.statistics
     WHERE table_schema = DATABASE() AND table_name = 'bills' AND index_name = 'uk_bills_customer_period'
);
SET @sql := IF(@idx = 0, 'ALTER TABLE bills ADD UNIQUE KEY uk_bills_customer_period (customer_id, period)', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

CREATE TABLE IF NOT EXISTS billing_no_seq (
    kind VARCHAR(16) NOT NULL,
    biz_date CHAR(6) NOT NULL,
    next_val BIGINT NOT NULL,
    PRIMARY KEY (kind, biz_date)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

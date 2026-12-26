SET @col := (
    SELECT COUNT(*) FROM information_schema.columns
     WHERE table_schema = DATABASE() AND table_name = 'claims' AND column_name = 'active_exception_id'
);
SET @sql := IF(@col = 0, 'ALTER TABLE claims ADD COLUMN active_exception_id BIGINT NULL', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

UPDATE claims SET active_exception_id = exception_id
 WHERE status IN ('待审批', '已赔付') AND active_exception_id IS NULL;

SET @idx := (
    SELECT COUNT(*) FROM information_schema.statistics
     WHERE table_schema = DATABASE() AND table_name = 'claims' AND index_name = 'uk_claims_active_exception'
);
SET @sql := IF(@idx = 0, 'ALTER TABLE claims ADD UNIQUE KEY uk_claims_active_exception (active_exception_id)', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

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

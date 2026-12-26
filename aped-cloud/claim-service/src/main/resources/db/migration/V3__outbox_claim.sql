SET @col := (
    SELECT COUNT(*) FROM information_schema.columns
     WHERE table_schema = DATABASE() AND table_name = 'outbox_event' AND column_name = 'claimed_at_ms'
);
SET @sql := IF(@col = 0, 'ALTER TABLE outbox_event ADD COLUMN claimed_at_ms BIGINT NULL', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col := (
    SELECT COUNT(*) FROM information_schema.columns
     WHERE table_schema = DATABASE() AND table_name = 'notifications' AND column_name = 'event_id'
);
SET @sql := IF(@col = 0, 'ALTER TABLE notifications ADD COLUMN event_id VARCHAR(64) NULL', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @idx := (
    SELECT COUNT(*) FROM information_schema.statistics
     WHERE table_schema = DATABASE() AND table_name = 'notifications' AND index_name = 'uk_notifications_event_id'
);
SET @sql := IF(@idx = 0, 'ALTER TABLE notifications ADD UNIQUE KEY uk_notifications_event_id (event_id)', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

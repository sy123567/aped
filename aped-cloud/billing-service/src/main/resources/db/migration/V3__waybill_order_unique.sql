SET @idx := (
    SELECT COUNT(*) FROM information_schema.statistics
     WHERE table_schema = DATABASE() AND table_name = 'waybills' AND index_name = 'uk_waybills_order_id'
);
SET @sql := IF(@idx = 0, 'ALTER TABLE waybills ADD UNIQUE KEY uk_waybills_order_id (order_id)', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

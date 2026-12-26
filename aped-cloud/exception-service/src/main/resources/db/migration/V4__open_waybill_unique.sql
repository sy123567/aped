-- 同一运单同时只允许一条未关闭异常单；关闭后生成列变 NULL，可以再登记。
SET @col := (
    SELECT COUNT(*) FROM information_schema.columns
     WHERE table_schema = DATABASE() AND table_name = 'exceptions' AND column_name = 'open_waybill_no'
);
SET @sql := IF(@col = 0,
    'ALTER TABLE exceptions ADD COLUMN open_waybill_no VARCHAR(255) GENERATED ALWAYS AS (CASE WHEN status <> ''已关闭'' AND waybill_no IS NOT NULL AND waybill_no <> '''' THEN waybill_no ELSE NULL END) STORED',
    'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @idx := (
    SELECT COUNT(*) FROM information_schema.statistics
     WHERE table_schema = DATABASE() AND table_name = 'exceptions' AND index_name = 'uk_exceptions_open_waybill'
);
SET @sql := IF(@idx = 0, 'ALTER TABLE exceptions ADD UNIQUE KEY uk_exceptions_open_waybill (open_waybill_no)', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 同一订单只允许一条未回滚揽收任务；回滚后生成列变 NULL，可以再派。
SET @col := (
    SELECT COUNT(*) FROM information_schema.columns
     WHERE table_schema = DATABASE() AND table_name = 'pickup_tasks' AND column_name = 'active_order_id'
);
SET @sql := IF(@col = 0,
    'ALTER TABLE pickup_tasks ADD COLUMN active_order_id BIGINT GENERATED ALWAYS AS (CASE WHEN status IN (''待接单'',''已接单'',''已揽收'') THEN order_id ELSE NULL END) STORED',
    'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @idx := (
    SELECT COUNT(*) FROM information_schema.statistics
     WHERE table_schema = DATABASE() AND table_name = 'pickup_tasks' AND index_name = 'uk_pickup_active_order'
);
SET @sql := IF(@idx = 0, 'ALTER TABLE pickup_tasks ADD UNIQUE KEY uk_pickup_active_order (active_order_id)', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 同一运单只允许一条非「派送异常」的派件任务。
SET @col := (
    SELECT COUNT(*) FROM information_schema.columns
     WHERE table_schema = DATABASE() AND table_name = 'delivery_tasks' AND column_name = 'active_waybill_no'
);
SET @sql := IF(@col = 0,
    'ALTER TABLE delivery_tasks ADD COLUMN active_waybill_no VARCHAR(255) GENERATED ALWAYS AS (CASE WHEN status IN (''待派送'',''派送中'',''已签收'') THEN waybill_no ELSE NULL END) STORED',
    'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @idx := (
    SELECT COUNT(*) FROM information_schema.statistics
     WHERE table_schema = DATABASE() AND table_name = 'delivery_tasks' AND index_name = 'uk_delivery_active_waybill'
);
SET @sql := IF(@idx = 0, 'ALTER TABLE delivery_tasks ADD UNIQUE KEY uk_delivery_active_waybill (active_waybill_no)', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

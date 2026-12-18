-- aped-cloud MySQL 初始化（2026-12-08）：建 12 个业务库 + 应用账号。
-- 仅在 mysql 数据卷首次创建时执行一次（docker-entrypoint-initdb.d 机制）；
-- 各服务 JDBC URL 带 createDatabaseIfNotExist=true，即使跳过本脚本库也会自动建，
-- 但应用账号 aped 必须由本脚本创建（否则服务连不上库）。
-- 字符集 utf8mb4：客户名、地址等中文正常存取。

CREATE DATABASE IF NOT EXISTS aped_auth CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE DATABASE IF NOT EXISTS aped_customer CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE DATABASE IF NOT EXISTS aped_order CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE DATABASE IF NOT EXISTS aped_rate CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE DATABASE IF NOT EXISTS aped_billing CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE DATABASE IF NOT EXISTS aped_dispatch CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE DATABASE IF NOT EXISTS aped_task CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE DATABASE IF NOT EXISTS aped_exception CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE DATABASE IF NOT EXISTS aped_claim CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE DATABASE IF NOT EXISTS aped_track CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE DATABASE IF NOT EXISTS aped_report CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE DATABASE IF NOT EXISTS aped_notify CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;

-- 应用账号：仅限 aped_ 开头的库（`\_` 转义下划线，否则 _ 是通配符）。
-- 密码 aped123 与 docker-compose.yml 里 MYSQL_PASSWORD 一致；仅本地开发默认值，生产须改。
CREATE USER IF NOT EXISTS 'aped'@'%' IDENTIFIED BY 'aped123';
GRANT ALL PRIVILEGES ON `aped\_%`.* TO 'aped'@'%';
FLUSH PRIVILEGES;

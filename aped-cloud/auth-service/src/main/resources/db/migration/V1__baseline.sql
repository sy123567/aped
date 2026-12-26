CREATE TABLE IF NOT EXISTS users (
    id BIGINT NOT NULL AUTO_INCREMENT,
    username VARCHAR(255) NOT NULL,
    pwd_hash VARCHAR(255) NULL,
    salt VARCHAR(255) NULL,
    role VARCHAR(255) NOT NULL,
    employee_id BIGINT NULL,
    customer_id BIGINT NULL,
    display_name VARCHAR(255) NULL,
    active BIT(1) NOT NULL DEFAULT 1,
    password_version INT NOT NULL DEFAULT 1,
    created_at VARCHAR(255) NULL,
    PRIMARY KEY (id),
    UNIQUE KEY UK_users_username (username)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

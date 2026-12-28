CREATE TABLE IF NOT EXISTS notifications (
    id BIGINT NOT NULL AUTO_INCREMENT,
    type VARCHAR(255) NULL,
    ref_no VARCHAR(255) NULL,
    content VARCHAR(255) NULL,
    recipient VARCHAR(255) NULL,
    created_at VARCHAR(255) NULL,
    is_read BIT(1) NULL,
    PRIMARY KEY (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS claims (
    id BIGINT NOT NULL AUTO_INCREMENT,
    exception_id BIGINT NULL,
    amount DOUBLE NULL,
    rule VARCHAR(255) NULL,
    status VARCHAR(255) NULL,
    approved_by VARCHAR(255) NULL,
    paid_at VARCHAR(255) NULL,
    evidence VARCHAR(255) NULL,
    PRIMARY KEY (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS employees (
    id BIGINT NOT NULL AUTO_INCREMENT,
    code VARCHAR(255) NULL,
    name VARCHAR(255) NULL,
    role VARCHAR(255) NULL,
    grid_code VARCHAR(255) NULL,
    PRIMARY KEY (id),
    UNIQUE KEY UK_employees_code (code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS pickup_tasks (
    id BIGINT NOT NULL AUTO_INCREMENT,
    order_id BIGINT NULL,
    courier_id BIGINT NULL,
    status VARCHAR(255) NULL,
    assigned_at VARCHAR(255) NULL,
    accepted_at VARCHAR(255) NULL,
    rollback_reason VARCHAR(255) NULL,
    PRIMARY KEY (id),
    KEY idx_pickup_order (order_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS delivery_tasks (
    id BIGINT NOT NULL AUTO_INCREMENT,
    waybill_no VARCHAR(255) NULL,
    courier_id BIGINT NULL,
    receiver VARCHAR(255) NULL,
    addr VARCHAR(255) NULL,
    status VARCHAR(255) NULL,
    signer VARCHAR(255) NULL,
    sign_way VARCHAR(255) NULL,
    signed_at VARCHAR(255) NULL,
    PRIMARY KEY (id),
    KEY idx_delivery_waybill (waybill_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS transit_logs (
    id BIGINT NOT NULL AUTO_INCREMENT,
    waybill_no VARCHAR(255) NULL,
    node VARCHAR(255) NULL,
    next_hop VARCHAR(255) NULL,
    flight VARCHAR(255) NULL,
    operator_id BIGINT NULL,
    security INT NULL,
    created_at VARCHAR(255) NULL,
    PRIMARY KEY (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS routing_hubs (
    code VARCHAR(255) NOT NULL,
    name VARCHAR(255) NULL,
    type VARCHAR(255) NULL,
    province VARCHAR(255) NULL,
    city VARCHAR(255) NULL,
    coverage VARCHAR(255) NULL,
    PRIMARY KEY (code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

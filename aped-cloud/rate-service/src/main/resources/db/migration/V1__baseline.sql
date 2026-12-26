CREATE TABLE IF NOT EXISTS products (
    code VARCHAR(255) NOT NULL,
    name VARCHAR(255) NULL,
    coef DOUBLE NULL,
    promise_hours INT NULL,
    first_kg DOUBLE NULL,
    first_price DOUBLE NULL,
    cont_price DOUBLE NULL,
    vol_divisor DOUBLE NULL,
    sort INT NULL,
    active INT NULL,
    PRIMARY KEY (code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS pricing_rules (
    `key` VARCHAR(255) NOT NULL,
    `value` DOUBLE NULL,
    unit VARCHAR(255) NULL,
    note VARCHAR(255) NULL,
    PRIMARY KEY (`key`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

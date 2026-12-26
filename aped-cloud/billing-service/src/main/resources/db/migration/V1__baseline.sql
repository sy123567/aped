CREATE TABLE IF NOT EXISTS bills (
    id BIGINT NOT NULL AUTO_INCREMENT,
    bill_no VARCHAR(255) NULL,
    customer_id BIGINT NULL,
    period VARCHAR(255) NULL,
    amount DOUBLE NULL,
    item_count INT NULL,
    status VARCHAR(255) NULL,
    created_at VARCHAR(255) NULL,
    paid_amount DOUBLE NULL,
    receipt_count INT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY UK_bills_bill_no (bill_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS bill_items (
    id BIGINT NOT NULL AUTO_INCREMENT,
    bill_id BIGINT NULL,
    waybill_no VARCHAR(255) NULL,
    product VARCHAR(255) NULL,
    fee DOUBLE NULL,
    signed_at VARCHAR(255) NULL,
    frozen INT NULL,
    PRIMARY KEY (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS receipts (
    id BIGINT NOT NULL AUTO_INCREMENT,
    bill_id BIGINT NULL,
    amount DOUBLE NULL,
    paid_at VARCHAR(255) NULL,
    voucher VARCHAR(255) NULL,
    operator VARCHAR(255) NULL,
    PRIMARY KEY (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS waybills (
    id BIGINT NOT NULL AUTO_INCREMENT,
    waybill_no VARCHAR(255) NULL,
    order_id BIGINT NULL,
    order_no VARCHAR(255) NULL,
    customer_id BIGINT NULL,
    sender VARCHAR(255) NULL,
    recv_name VARCHAR(255) NULL,
    recv_addr VARCHAR(255) NULL,
    product VARCHAR(255) NULL,
    first_kg DOUBLE NULL,
    first_price DOUBLE NULL,
    cont_price DOUBLE NULL,
    vol_divisor DOUBLE NULL,
    insured DOUBLE NULL,
    fee DOUBLE NULL,
    fee_detail VARCHAR(255) NULL,
    status VARCHAR(255) NULL,
    created_at VARCHAR(255) NULL,
    promise_time VARCHAR(255) NULL,
    signed_at VARCHAR(255) NULL,
    fee_snapshot LONGTEXT NULL,
    dest_zone VARCHAR(255) NULL,
    PRIMARY KEY (id),
    UNIQUE KEY UK_waybills_waybill_no (waybill_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

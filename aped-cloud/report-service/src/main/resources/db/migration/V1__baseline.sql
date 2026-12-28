CREATE TABLE IF NOT EXISTS kpi_weights (
    metric VARCHAR(255) NOT NULL,
    label VARCHAR(255) NULL,
    weight DOUBLE NULL,
    direction INT NULL,
    note VARCHAR(255) NULL,
    PRIMARY KEY (metric)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

package com.aped.billing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

@SpringBootTest
class BillGenerateIdempotencyTest {

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void customerPeriodUnique() {
        jdbc.update("DELETE FROM bill_items");
        jdbc.update("DELETE FROM receipts");
        jdbc.update("DELETE FROM bills");
        jdbc.update("""
                INSERT INTO bills (bill_no, customer_id, period, amount, item_count, status, created_at, paid_amount, receipt_count)
                VALUES ('BILL2612260001', 2, '2026-12', 10, 1, '待确认', '2026-12-26 00:00:00', 0, 0)
                """);
        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update("""
                INSERT INTO bills (bill_no, customer_id, period, amount, item_count, status, created_at, paid_amount, receipt_count)
                VALUES ('BILL2612260002', 2, '2026-12', 10, 1, '待确认', '2026-12-26 00:00:00', 0, 0)
                """));
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM bills WHERE customer_id=2 AND period='2026-12'", Integer.class);
        assertEquals(1, n);
    }
}

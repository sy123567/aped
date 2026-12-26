package com.aped.claim;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

@SpringBootTest
class ClaimActiveExceptionUniqueTest {

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void onlyOneActiveClaimPerException() {
        jdbc.update("DELETE FROM claims");
        jdbc.update("""
                INSERT INTO claims (exception_id, amount, rule, status, evidence, active_exception_id)
                VALUES (9, 100, 'r', '待审批', '', 9)
                """);
        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update("""
                INSERT INTO claims (exception_id, amount, rule, status, evidence, active_exception_id)
                VALUES (9, 80, 'r2', '待审批', '', 9)
                """));
        jdbc.update("UPDATE claims SET status='已驳回', active_exception_id=NULL WHERE exception_id=9");
        jdbc.update("""
                INSERT INTO claims (exception_id, amount, rule, status, evidence, active_exception_id)
                VALUES (9, 80, 'r2', '待审批', '', 9)
                """);
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM claims WHERE exception_id=9", Integer.class);
        assertEquals(2, n);
    }
}

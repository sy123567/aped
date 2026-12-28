package com.aped.billing;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** 账单号 / 运单号号段：Asia/Shanghai 日切，行锁递增。 */
@Component
public class BillingNoAllocator {

    static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyMMdd");

    private final JdbcTemplate jdbc;

    public BillingNoAllocator(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional
    public String next(String kind, String prefix, int width) {
        String day = LocalDate.now(ZONE).format(DAY);
        jdbc.update("""
                INSERT INTO billing_no_seq (kind, biz_date, next_val) VALUES (?, ?, LAST_INSERT_ID(1))
                ON DUPLICATE KEY UPDATE next_val = LAST_INSERT_ID(next_val + 1)
                """, kind, day);
        Long next = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        if (next == null) throw new IllegalStateException("发号失败");
        return prefix + day + String.format("%0" + width + "d", next);
    }
}

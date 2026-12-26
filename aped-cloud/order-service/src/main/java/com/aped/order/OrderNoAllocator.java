package com.aped.order;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 订单号段：按 Asia/Shanghai 日切，格式 SO + yyMMdd + 8 位流水。
 * 对 order_no_seq 行加锁后递增，高并发下不靠 COUNT+撞号重试。
 */
@Component
public class OrderNoAllocator {

    static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyMMdd");

    private final JdbcTemplate jdbc;

    public OrderNoAllocator(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional
    public String next() {
        String day = LocalDate.now(ZONE).format(DAY);
        // LAST_INSERT_ID(expr) 把本次分配值记在连接上，并发下也不会读到别人的号。
        jdbc.update("""
                INSERT INTO order_no_seq (biz_date, next_val) VALUES (?, LAST_INSERT_ID(1))
                ON DUPLICATE KEY UPDATE next_val = LAST_INSERT_ID(next_val + 1)
                """, day);
        Long next = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        if (next == null || next > 99_999_999L) {
            throw new IllegalStateException("当日订单号流水已用尽");
        }
        return "SO" + day + String.format("%08d", next);
    }
}

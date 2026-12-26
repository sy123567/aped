package com.aped.order;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

@SpringBootTest
class OrderNoAllocatorTest {

    @Autowired
    OrderNoAllocator allocator;

    @Autowired
    JdbcTemplate jdbc;

    @BeforeEach
    void clean() {
        jdbc.update("DELETE FROM order_no_seq");
    }

    @Test
    void formatAndShanghaiDayCut() {
        String no = allocator.next();
        String day = LocalDate.now(ZoneId.of("Asia/Shanghai")).format(DateTimeFormatter.ofPattern("yyMMdd"));
        assertTrue(no.matches("SO\\d{14}"), no);
        assertEquals("SO" + day + "00000001", no);
        assertEquals("SO" + day + "00000002", allocator.next());
    }

    @Test
    void concurrentAllocateNoDuplicate() throws Exception {
        int n = 40;
        ExecutorService pool = Executors.newFixedThreadPool(8);
        Set<String> nos = ConcurrentHashMap.newKeySet();
        java.util.concurrent.ConcurrentLinkedQueue<Throwable> errors = new java.util.concurrent.ConcurrentLinkedQueue<>();
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(n);
        for (int i = 0; i < n; i++) {
            pool.submit(() -> {
                try {
                    start.await();
                    nos.add(allocator.next());
                } catch (Throwable e) {
                    errors.add(e);
                } finally {
                    done.countDown();
                }
            });
        }
        start.countDown();
        assertTrue(done.await(30, TimeUnit.SECONDS));
        pool.shutdownNow();
        assertTrue(errors.isEmpty(), () -> "并发发号失败: " + errors.peek());
        Long seq = jdbc.queryForObject("SELECT next_val FROM order_no_seq", Long.class);
        assertEquals(n, seq == null ? -1 : seq.intValue());
        assertEquals(n, nos.size());
        assertEquals(n, new HashSet<>(nos).size());
    }
}

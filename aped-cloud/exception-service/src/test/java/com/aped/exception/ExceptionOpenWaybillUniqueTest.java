package com.aped.exception;

import static org.junit.jupiter.api.Assertions.assertEquals;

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
class ExceptionOpenWaybillUniqueTest {

    @Autowired
    ExceptionStore store;

    @Autowired
    JdbcTemplate jdbc;

    @BeforeEach
    void clean() {
        jdbc.update("DELETE FROM exceptions");
    }

    @Test
    void concurrentCreateOrGetOpenKeepsOneOpenException() throws Exception {
        int n = 8;
        ConcurrentHashMap<Long, Boolean> ids = new ConcurrentHashMap<>();
        ConcurrentHashMap<String, Boolean> errors = new ConcurrentHashMap<>();
        ExecutorService pool = Executors.newFixedThreadPool(n);
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(n);
        for (int i = 0; i < n; i++) {
            pool.submit(() -> {
                try {
                    start.await();
                    ExceptionRecord r = store.createOrGetOpen("WB9001", "拒收", "", "并发重试");
                    ids.put(r.getId(), true);
                } catch (Exception e) {
                    errors.put(e.toString(), true);
                } finally {
                    done.countDown();
                }
            });
        }
        start.countDown();
        if (!done.await(20, TimeUnit.SECONDS)) throw new AssertionError("timeout");
        pool.shutdownNow();
        if (!errors.isEmpty()) throw new AssertionError(errors.keySet().toString());
        Integer open = jdbc.queryForObject(
                "SELECT COUNT(*) FROM exceptions WHERE waybill_no='WB9001' AND status <> '已关闭'",
                Integer.class);
        assertEquals(1, open);
        assertEquals(1, ids.size());
    }
}

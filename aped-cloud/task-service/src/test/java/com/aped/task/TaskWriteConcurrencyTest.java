package com.aped.task;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

@SpringBootTest
class TaskWriteConcurrencyTest {

    @Autowired
    TaskWriteTx writes;

    @Autowired
    JdbcTemplate jdbc;

    @BeforeEach
    void clean() {
        jdbc.update("DELETE FROM pickup_tasks");
        jdbc.update("DELETE FROM delivery_tasks");
    }

    @Test
    void concurrentPickupAssignCreatesOneActiveTask() throws Exception {
        int n = 12;
        AtomicInteger ok = new AtomicInteger();
        AtomicInteger conflict = new AtomicInteger();
        runConcurrent(n, () -> {
            try {
                writes.assignPickup(1001L, 2L);
                ok.incrementAndGet();
            } catch (TaskWriteTx.Conflict | org.springframework.dao.CannotAcquireLockException e) {
                conflict.incrementAndGet();
            }
        });
        assertEquals(1, ok.get());
        assertEquals(n - 1, conflict.get());
        Integer active = jdbc.queryForObject(
                "SELECT COUNT(*) FROM pickup_tasks WHERE order_id=1001 AND status <> '已回滚'", Integer.class);
        assertEquals(1, active);
    }

    @Test
    void concurrentDeliveryAssignCreatesOneActiveTask() throws Exception {
        int n = 12;
        AtomicInteger ok = new AtomicInteger();
        runConcurrent(n, () -> {
            try {
                writes.assignDelivery("WB1001", 2L, "收件人", "地址");
                ok.incrementAndGet();
            } catch (TaskWriteTx.Conflict | org.springframework.dao.CannotAcquireLockException ignored) {
                // 并发下只允许一条有效派件任务
            }
        });
        assertEquals(1, ok.get());
        Integer active = jdbc.queryForObject(
                "SELECT COUNT(*) FROM delivery_tasks WHERE waybill_no='WB1001' AND status <> '派送异常'", Integer.class);
        assertEquals(1, active);
    }

    @Test
    void concurrentClaimPickupOnlyOneWins() throws Exception {
        PickupTask created = writes.assignPickup(1003L, 2L);
        writes.acceptPickup(created.getId());
        AtomicInteger ok = new AtomicInteger();
        runConcurrent(8, () -> {
            try {
                writes.claimPickup(created.getId());
                ok.incrementAndGet();
            } catch (TaskWriteTx.Conflict ignored) {
            }
        });
        assertEquals(1, ok.get());
        String status = jdbc.queryForObject("SELECT status FROM pickup_tasks WHERE id=?", String.class, created.getId());
        assertEquals("已揽收", status);
    }

    @Test
    void acceptAndRollbackCannotBothWin() throws Exception {
        PickupTask created = writes.assignPickup(1002L, 2L);
        AtomicInteger acceptOk = new AtomicInteger();
        AtomicInteger rollbackOk = new AtomicInteger();
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(2);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        pool.submit(() -> {
            try {
                start.await();
                writes.acceptPickup(created.getId());
                acceptOk.incrementAndGet();
            } catch (Exception ignored) {
            } finally {
                done.countDown();
            }
        });
        pool.submit(() -> {
            try {
                start.await();
                writes.rollbackPickup(created.getId(), "超时未接单");
                rollbackOk.incrementAndGet();
            } catch (Exception ignored) {
            } finally {
                done.countDown();
            }
        });
        start.countDown();
        assertTrue(done.await(15, TimeUnit.SECONDS));
        pool.shutdownNow();
        assertEquals(1, acceptOk.get() + rollbackOk.get());
        String status = jdbc.queryForObject("SELECT status FROM pickup_tasks WHERE id=?", String.class, created.getId());
        assertTrue("已接单".equals(status) || "已回滚".equals(status), status);
    }

    @Test
    void signAndFailCannotOverwriteEachOther() throws Exception {
        DeliveryTask created = writes.assignDelivery("WB1002", 2L, "收件人", "地址");
        AtomicInteger signOk = new AtomicInteger();
        AtomicInteger failOk = new AtomicInteger();
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(2);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        pool.submit(() -> {
            try {
                start.await();
                writes.signDelivery(created.getId(), "甲", "本人签收", "2026-12-26 10:00:00");
                signOk.incrementAndGet();
            } catch (Exception ignored) {
            } finally {
                done.countDown();
            }
        });
        pool.submit(() -> {
            try {
                start.await();
                writes.failDelivery(created.getId());
                failOk.incrementAndGet();
            } catch (Exception ignored) {
            } finally {
                done.countDown();
            }
        });
        start.countDown();
        assertTrue(done.await(15, TimeUnit.SECONDS));
        pool.shutdownNow();
        assertEquals(1, signOk.get() + failOk.get());
        String status = jdbc.queryForObject("SELECT status FROM delivery_tasks WHERE id=?", String.class, created.getId());
        assertTrue("已签收".equals(status) || "派送异常".equals(status), status);
        if ("已签收".equals(status)) {
            String signer = jdbc.queryForObject("SELECT signer FROM delivery_tasks WHERE id=?", String.class, created.getId());
            assertEquals("甲", signer);
        }
    }

    private static void runConcurrent(int n, Runnable action) throws InterruptedException {
        ExecutorService pool = Executors.newFixedThreadPool(n);
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(n);
        List<Throwable> errors = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            pool.submit(() -> {
                try {
                    start.await();
                    action.run();
                } catch (Throwable e) {
                    synchronized (errors) {
                        errors.add(e);
                    }
                } finally {
                    done.countDown();
                }
            });
        }
        start.countDown();
        assertTrue(done.await(20, TimeUnit.SECONDS));
        pool.shutdownNow();
        assertTrue(errors.isEmpty(), () -> String.valueOf(errors.get(0)));
    }
}

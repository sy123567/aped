package com.aped.billing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.jdbc.core.JdbcTemplate;

@SpringBootTest
class WaybillCreateIdempotencyTest {

    @Autowired
    WaybillController controller;

    @Autowired
    JdbcTemplate jdbc;

    @MockBean
    RateClient rateClient;

    @BeforeEach
    void stubs() {
        jdbc.update("DELETE FROM waybills");
        java.util.LinkedHashMap<String, Object> fee = new java.util.LinkedHashMap<>();
        fee.put("product", "隔日达");
        fee.put("total", 12);
        fee.put("detail", "测试");
        fee.put("promise_hours", 48);
        fee.put("chargeKg", 1);
        fee.put("volWeight", 1);
        fee.put("dims", "");
        fee.put("zone", "A");
        fee.put("zone_label", "同城");
        fee.put("zone_coef", 1);
        fee.put("items", List.of());
        when(rateClient.quote(any())).thenReturn(Map.of("ok", true, "data", fee));
        when(rateClient.rates()).thenReturn(Map.of(
                "ok", true,
                "data", List.of(Map.of(
                        "name", "隔日达",
                        "first_kg", 1,
                        "first_price", 12,
                        "cont_price", 4,
                        "vol_divisor", 6000))));
    }

    @Test
    void concurrentCreateSameOrderKeepsOneWaybill() throws Exception {
        int n = 8;
        ConcurrentHashMap<String, Boolean> nos = new ConcurrentHashMap<>();
        ExecutorService pool = Executors.newFixedThreadPool(n);
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(n);
        for (int i = 0; i < n; i++) {
            pool.submit(() -> {
                try {
                    start.await();
                    var resp = controller.create(Map.of(
                            "orderId", 77,
                            "customerId", 1,
                            "orderNo", "SO26122600000077",
                            "product", "隔日达",
                            "weight", 1,
                            "destAddr", "杭州市西湖区"));
                    @SuppressWarnings("unchecked")
                    Map<String, Object> body = (Map<String, Object>) resp.getBody();
                    @SuppressWarnings("unchecked")
                    Map<String, Object> data = (Map<String, Object>) body.get("data");
                    nos.put(String.valueOf(data.get("waybill_no")), true);
                } catch (Exception e) {
                    throw new RuntimeException(e);
                } finally {
                    done.countDown();
                }
            });
        }
        start.countDown();
        if (!done.await(20, TimeUnit.SECONDS)) throw new AssertionError("timeout");
        pool.shutdownNow();
        Integer rows = jdbc.queryForObject("SELECT COUNT(*) FROM waybills WHERE order_id=77", Integer.class);
        assertEquals(1, rows);
        assertEquals(1, nos.size());
    }
}

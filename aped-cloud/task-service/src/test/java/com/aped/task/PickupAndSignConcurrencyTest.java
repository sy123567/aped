package com.aped.task;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

@SpringBootTest
@AutoConfigureMockMvc
@org.springframework.test.context.TestPropertySource(properties = {
        "aped.outbox.enabled=true",
        "spring.rabbitmq.username=aped",
        "spring.rabbitmq.password=aped123"
})
class PickupAndSignConcurrencyTest {

    private static final String SECRET = "test-secret-for-unit-test-only-32bytes!";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    TaskWriteTx writes;

    @MockBean
    OrderClient orderClient;

    @MockBean
    BillingClient billingClient;

    @MockBean
    ExceptionClient exceptionClient;

    private final ConcurrentHashMap<Long, Map<String, Object>> waybillsByOrder = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, String> waybillStatus = new ConcurrentHashMap<>();
    private final AtomicInteger waybillCreates = new AtomicInteger();

    @BeforeEach
    void setup() throws Exception {
        jdbc.update("DELETE FROM pickup_tasks");
        jdbc.update("DELETE FROM delivery_tasks");
        waybillsByOrder.clear();
        waybillStatus.clear();
        waybillCreates.set(0);

        when(orderClient.get(anyLong())).thenAnswer(inv -> {
            Map<String, Object> order = new LinkedHashMap<>();
            order.put("id", inv.getArgument(0));
            order.put("order_no", "SO26122600000088");
            order.put("customer_id", 1);
            order.put("sender", "张三");
            order.put("recv_name", "收件人");
            order.put("recv_addr", "杭州市西湖区");
            order.put("status", "待揽收");
            return Map.of("ok", true, "data", order);
        });
        when(orderClient.setStatus(anyLong(), any())).thenReturn(Map.of("ok", true, "data", Map.of()));
        when(billingClient.createWaybill(any())).thenAnswer(inv -> {
            @SuppressWarnings("unchecked")
            Map<String, Object> req = inv.getArgument(0);
            Long orderId = ((Number) req.get("orderId")).longValue();
            return waybillsByOrder.computeIfAbsent(orderId, id -> {
                waybillCreates.incrementAndGet();
                String no = "8800001";
                waybillStatus.put(no, "已揽收");
                Map<String, Object> data = new LinkedHashMap<>();
                data.put("waybill_no", no);
                data.put("fee", 12);
                data.put("detail", "测试");
                data.put("promise_time", "2026-12-28 10:00:00");
                data.put("chargeKg", 1);
                data.put("volWeight", 1);
                data.put("items", java.util.List.of());
                return Map.of("ok", true, "data", data);
            });
        });
        when(billingClient.getWaybill(anyString())).thenAnswer(inv -> {
            String no = inv.getArgument(0);
            return Map.of("ok", true, "data", Map.of(
                    "waybill_no", no,
                    "status", waybillStatus.getOrDefault(no, "派送中"),
                    "promise_time", "2026-12-28 10:00:00"));
        });
        when(billingClient.setWaybillStatus(anyString(), any())).thenAnswer(inv -> {
            String no = inv.getArgument(0);
            @SuppressWarnings("unchecked")
            Map<String, Object> body = inv.getArgument(1);
            waybillStatus.put(no, String.valueOf(body.get("to")));
            return Map.of("ok", true, "data", Map.of("waybill_no", no, "status", body.get("to")));
        });
        when(exceptionClient.create(any())).thenReturn(Map.of("ok", true, "data", Map.of("id", 1)));
    }

    @Test
    void secondPickupIsRejected() throws Exception {
        PickupTask task = writes.assignPickup(89L, 2L);
        writes.acceptPickup(task.getId());
        String token = token();
        var first = mvc.perform(MockMvcRequestBuilders.post("/pickup")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"task_id\":" + task.getId() + ",\"weight\":1.2}"))
                .andReturn();
        var second = mvc.perform(MockMvcRequestBuilders.post("/pickup")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"task_id\":" + task.getId() + ",\"weight\":1.2}"))
                .andReturn();
        assertEquals(200, first.getResponse().getStatus());
        assertEquals(400, second.getResponse().getStatus());
    }

    @Test
    void concurrentPickupCreatesOneWaybill() throws Exception {
        PickupTask task = writes.assignPickup(88L, 2L);
        writes.acceptPickup(task.getId());
        String token = token();
        int n = 8;
        ExecutorService pool = Executors.newFixedThreadPool(n);
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(n);
        AtomicInteger ok = new AtomicInteger();
        for (int i = 0; i < n; i++) {
            pool.submit(() -> {
                try {
                    start.await();
                    var result = mvc.perform(MockMvcRequestBuilders.post("/pickup")
                                    .header("Authorization", "Bearer " + token)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"task_id\":" + task.getId() + ",\"weight\":1.2}"))
                            .andReturn();
                    if (result.getResponse().getStatus() == 200) {
                        ok.incrementAndGet();
                    }
                } catch (Exception e) {
                    throw new RuntimeException(e);
                } finally {
                    done.countDown();
                }
            });
        }
        start.countDown();
        assertTrue(done.await(20, TimeUnit.SECONDS));
        pool.shutdownNow();
        assertEquals(1, ok.get());
        assertEquals(1, waybillCreates.get());
        assertEquals(1, waybillsByOrder.size());
        String status = jdbc.queryForObject("SELECT status FROM pickup_tasks WHERE id=?", String.class, task.getId());
        assertEquals("已揽收", status);
    }

    @Test
    void concurrentSignAndFailKeepTaskAndWaybillAligned() throws Exception {
        DeliveryTask task = writes.assignDelivery("WB8801", 2L, "收件人", "地址");
        waybillStatus.put("WB8801", "派送中");
        String token = token();
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(2);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        pool.submit(() -> {
            try {
                start.await();
                mvc.perform(MockMvcRequestBuilders.post("/delivery/sign")
                                .header("Authorization", "Bearer " + token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"id\":" + task.getId() + ",\"signer\":\"甲\",\"sign_way\":\"本人签收\"}"))
                        .andReturn();
            } catch (Exception e) {
                throw new RuntimeException(e);
            } finally {
                done.countDown();
            }
        });
        pool.submit(() -> {
            try {
                start.await();
                mvc.perform(MockMvcRequestBuilders.post("/delivery/fail")
                                .header("Authorization", "Bearer " + token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"id\":" + task.getId() + ",\"type\":\"拒收\",\"desc\":\"拒收\"}"))
                        .andReturn();
            } catch (Exception e) {
                throw new RuntimeException(e);
            } finally {
                done.countDown();
            }
        });
        start.countDown();
        assertTrue(done.await(20, TimeUnit.SECONDS));
        pool.shutdownNow();
        String taskStatus = jdbc.queryForObject("SELECT status FROM delivery_tasks WHERE id=?", String.class, task.getId());
        String wb = waybillStatus.get("WB8801");
        if ("已签收".equals(taskStatus)) {
            assertEquals("已签收", wb);
        } else {
            assertEquals("派送异常", taskStatus);
            assertEquals("异常", wb);
        }
    }

    private static String token() throws Exception {
        String header = b64("{\"alg\":\"HS256\",\"typ\":\"JWT\"}");
        long exp = Instant.now().getEpochSecond() + 3600;
        String payload = b64("{\"sub\":\"admin\",\"uid\":1,\"role\":\"admin\",\"cid\":null,\"eid\":null,\"exp\":" + exp + "}");
        String data = header + "." + payload;
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        String sig = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
        return data + "." + sig;
    }

    private static String b64(String s) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(s.getBytes(StandardCharsets.UTF_8));
    }
}

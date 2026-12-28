package com.aped.task;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

import feign.FeignException;
import feign.Request;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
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
    private final ConcurrentHashMap<Long, String> orderStatuses = new ConcurrentHashMap<>();
    private final Object orderStatusLock = new Object();
    private final AtomicInteger waybillCreates = new AtomicInteger();
    private final AtomicBoolean failNextWaybillStatus = new AtomicBoolean();
    private final AtomicBoolean failNextExceptionCreate = new AtomicBoolean();

    @BeforeEach
    void setup() throws Exception {
        jdbc.update("DELETE FROM pickup_tasks");
        jdbc.update("DELETE FROM delivery_tasks");
        waybillsByOrder.clear();
        waybillStatus.clear();
        orderStatuses.clear();
        waybillCreates.set(0);
        failNextWaybillStatus.set(false);
        failNextExceptionCreate.set(false);

        when(orderClient.get(anyLong())).thenAnswer(inv -> {
            Long id = inv.getArgument(0);
            Map<String, Object> order = new LinkedHashMap<>();
            order.put("id", id);
            order.put("order_no", "SO26122600000088");
            order.put("customer_id", 1);
            order.put("sender", "张三");
            order.put("recv_name", "收件人");
            order.put("recv_addr", "杭州市西湖区");
            synchronized (orderStatusLock) {
                order.put("status", orderStatuses.getOrDefault(id, "待揽收"));
            }
            return Map.of("ok", true, "data", order);
        });
        when(orderClient.setStatus(anyLong(), any())).thenAnswer(inv -> {
            Long id = inv.getArgument(0);
            @SuppressWarnings("unchecked")
            Map<String, Object> body = inv.getArgument(1);
            String expected = body.get("expected") == null ? null : String.valueOf(body.get("expected"));
            String status = String.valueOf(body.get("status"));
            synchronized (orderStatusLock) {
                String current = orderStatuses.getOrDefault(id, "待揽收");
                if (expected != null && !expected.equals(current)) {
                    throw badRequest("订单状态为「" + current + "」，不能变更为「" + status + "」");
                }
                orderStatuses.put(id, status);
            }
            return Map.of("ok", true, "data", Map.of("status", status));
        });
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
        when(billingClient.getWaybillByOrder(anyLong())).thenAnswer(inv -> {
            Long orderId = inv.getArgument(0);
            Map<String, Object> created = waybillsByOrder.get(orderId);
            if (created == null) {
                throw notFound();
            }
            @SuppressWarnings("unchecked")
            Map<String, Object> data = (Map<String, Object>) created.get("data");
            String no = String.valueOf(data.get("waybill_no"));
            Map<String, Object> row = new LinkedHashMap<>(data);
            row.put("order_id", orderId);
            row.put("status", waybillStatus.getOrDefault(no, "已揽收"));
            row.put("fee_detail", data.get("detail"));
            return Map.of("ok", true, "data", row);
        });
        when(billingClient.setWaybillStatus(anyString(), any())).thenAnswer(inv -> {
            if (failNextWaybillStatus.compareAndSet(true, false)) {
                throw new RuntimeException("billing unavailable");
            }
            String no = inv.getArgument(0);
            @SuppressWarnings("unchecked")
            Map<String, Object> body = inv.getArgument(1);
            String to = String.valueOf(body.get("to"));
            String current = waybillStatus.getOrDefault(no, "派送中");
            if ("已签收".equals(current) && "异常".equals(to)) {
                throw new RuntimeException("cannot mark signed waybill as exception");
            }
            if ("异常".equals(current) && "已签收".equals(to)) {
                throw new RuntimeException("cannot sign exception waybill");
            }
            waybillStatus.put(no, to);
            return Map.of("ok", true, "data", Map.of("waybill_no", no, "status", to));
        });
        when(exceptionClient.create(any())).thenAnswer(inv -> {
            if (failNextExceptionCreate.compareAndSet(true, false)) {
                throw new RuntimeException("exception service unavailable");
            }
            return Map.of("ok", true, "data", Map.of("id", 1));
        });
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
        assertTrue(ok.get() >= 1);
        assertEquals(1, waybillCreates.get());
        assertEquals(1, waybillsByOrder.size());
        String status = jdbc.queryForObject("SELECT status FROM pickup_tasks WHERE id=?", String.class, task.getId());
        assertEquals("已揽收", status);
    }

    @Test
    void pickupRetryAfterClaimWithoutWaybillCreatesOneWaybill() throws Exception {
        PickupTask task = writes.assignPickup(90L, 2L);
        writes.acceptPickup(task.getId());
        writes.claimPickup(task.getId());
        assertEquals("已揽收", jdbc.queryForObject(
                "SELECT status FROM pickup_tasks WHERE id=?", String.class, task.getId()));
        assertEquals(0, waybillCreates.get());

        var retry = mvc.perform(MockMvcRequestBuilders.post("/pickup")
                        .header("Authorization", "Bearer " + token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"task_id\":" + task.getId() + ",\"weight\":1.2}"))
                .andReturn();
        assertEquals(200, retry.getResponse().getStatus());
        assertEquals(1, waybillCreates.get());
        assertEquals(1, waybillsByOrder.size());
        assertEquals("已揽收", jdbc.queryForObject(
                "SELECT status FROM pickup_tasks WHERE id=?", String.class, task.getId()));
        assertEquals("已揽收", orderStatuses.get(90L));
    }

    @Test
    void pickupRetryWhenWaybillExistsButOrderStillPendingCompletesOrder() throws Exception {
        PickupTask task = writes.assignPickup(91L, 2L);
        writes.acceptPickup(task.getId());
        writes.claimPickup(task.getId());
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("waybill_no", "8800091");
        data.put("fee", 12);
        data.put("detail", "测试");
        data.put("promise_time", "2026-12-28 10:00:00");
        data.put("chargeKg", 1);
        data.put("volWeight", 1);
        data.put("items", java.util.List.of());
        waybillsByOrder.put(91L, Map.of("ok", true, "data", data));
        waybillStatus.put("8800091", "已揽收");
        orderStatuses.put(91L, "待揽收");

        var retry = mvc.perform(MockMvcRequestBuilders.post("/pickup")
                        .header("Authorization", "Bearer " + token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"task_id\":" + task.getId() + ",\"weight\":1.2}"))
                .andReturn();
        assertEquals(200, retry.getResponse().getStatus());
        assertEquals("已揽收", orderStatuses.get(91L));
        assertEquals(0, waybillCreates.get());
        assertEquals(1, waybillsByOrder.size());
        assertEquals("已揽收", jdbc.queryForObject(
                "SELECT status FROM pickup_tasks WHERE id=?", String.class, task.getId()));
    }

    @Test
    void pickupRetryDoesNotOverwriteCancelledOrder() throws Exception {
        PickupTask task = writes.assignPickup(92L, 2L);
        writes.acceptPickup(task.getId());
        writes.claimPickup(task.getId());
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("waybill_no", "8800092");
        data.put("fee", 12);
        data.put("detail", "测试");
        data.put("promise_time", "2026-12-28 10:00:00");
        waybillsByOrder.put(92L, Map.of("ok", true, "data", data));
        orderStatuses.put(92L, "已取消");

        var retry = mvc.perform(MockMvcRequestBuilders.post("/pickup")
                        .header("Authorization", "Bearer " + token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"task_id\":" + task.getId() + ",\"weight\":1.2}"))
                .andReturn();
        assertEquals(400, retry.getResponse().getStatus());
        assertEquals("已取消", orderStatuses.get(92L));
        assertEquals(0, waybillCreates.get());
    }

    @Test
    void pickupDoesNotCreateWaybillWhenCancellationWinsBeforeReservation() throws Exception {
        PickupTask task = writes.assignPickup(93L, 2L);
        writes.acceptPickup(task.getId());
        orderStatuses.put(93L, "已取消");

        var result = mvc.perform(MockMvcRequestBuilders.post("/pickup")
                        .header("Authorization", "Bearer " + token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"task_id\":" + task.getId() + ",\"weight\":1.2}"))
                .andReturn();

        assertEquals(400, result.getResponse().getStatus());
        assertEquals("已取消", orderStatuses.get(93L));
        assertEquals(0, waybillCreates.get());
        assertEquals("已接单", jdbc.queryForObject(
                "SELECT status FROM pickup_tasks WHERE id=?", String.class, task.getId()));
    }

    @Test
    void concurrentPickupAndCancelCannotLeaveCancelledOrderWithWaybill() throws Exception {
        String token = token();
        for (int i = 0; i < 12; i++) {
            long orderId = 200L + i;
            PickupTask task = writes.assignPickup(orderId, 2L);
            writes.acceptPickup(task.getId());
            orderStatuses.put(orderId, "待揽收");
            CountDownLatch start = new CountDownLatch(1);
            CountDownLatch done = new CountDownLatch(2);
            ExecutorService pool = Executors.newFixedThreadPool(2);
            pool.submit(() -> {
                try {
                    start.await();
                    mvc.perform(MockMvcRequestBuilders.post("/pickup")
                                    .header("Authorization", "Bearer " + token)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"task_id\":" + task.getId() + ",\"weight\":1.2}"))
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
                    cancelIfPending(orderId);
                } catch (Exception e) {
                    throw new RuntimeException(e);
                } finally {
                    done.countDown();
                }
            });
            start.countDown();
            assertTrue(done.await(20, TimeUnit.SECONDS));
            pool.shutdownNow();
            String orderStatus = orderStatuses.get(orderId);
            boolean hasWaybill = waybillsByOrder.containsKey(orderId);
            assertTrue(!("已取消".equals(orderStatus) && hasWaybill),
                    "cancelled order " + orderId + " must not keep a waybill");
            if ("已取消".equals(orderStatus)) {
                assertEquals(false, hasWaybill);
            } else {
                assertEquals("已揽收", orderStatus);
                assertEquals(true, hasWaybill);
            }
        }
    }

    /** 模拟订单取消：仅待派单/待揽收可取消，与揽收的 expected=待揽收 推进互斥。 */
    private boolean cancelIfPending(long orderId) {
        synchronized (orderStatusLock) {
            String current = orderStatuses.getOrDefault(orderId, "待揽收");
            if ("待派单".equals(current) || "待揽收".equals(current)) {
                orderStatuses.put(orderId, "已取消");
                return true;
            }
            return false;
        }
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

    @Test
    void signRetryAfterWaybillUpdateFailureCompletesWaybill() throws Exception {
        DeliveryTask task = writes.assignDelivery("WB8802", 2L, "收件人", "地址");
        waybillStatus.put("WB8802", "派送中");
        failNextWaybillStatus.set(true);
        String token = token();
        var first = mvc.perform(MockMvcRequestBuilders.post("/delivery/sign")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"id\":" + task.getId() + ",\"signer\":\"甲\",\"sign_way\":\"本人签收\"}"))
                .andReturn();
        assertEquals(503, first.getResponse().getStatus());
        assertEquals("已签收", jdbc.queryForObject(
                "SELECT status FROM delivery_tasks WHERE id=?", String.class, task.getId()));
        assertEquals("派送中", waybillStatus.get("WB8802"));

        var retry = mvc.perform(MockMvcRequestBuilders.post("/delivery/sign")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"id\":" + task.getId() + ",\"signer\":\"甲\",\"sign_way\":\"本人签收\"}"))
                .andReturn();
        assertEquals(200, retry.getResponse().getStatus());
        assertEquals("已签收", jdbc.queryForObject(
                "SELECT status FROM delivery_tasks WHERE id=?", String.class, task.getId()));
        assertEquals("已签收", waybillStatus.get("WB8802"));

        var failAfterSign = mvc.perform(MockMvcRequestBuilders.post("/delivery/fail")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"id\":" + task.getId() + ",\"type\":\"拒收\",\"desc\":\"拒收\"}"))
                .andReturn();
        assertEquals(400, failAfterSign.getResponse().getStatus());
        assertEquals("已签收", waybillStatus.get("WB8802"));
    }

    @Test
    void failRetryAfterDownstreamFailureCompletesExceptionAndWaybill() throws Exception {
        DeliveryTask task = writes.assignDelivery("WB8803", 2L, "收件人", "地址");
        waybillStatus.put("WB8803", "派送中");
        failNextExceptionCreate.set(true);
        String token = token();
        var first = mvc.perform(MockMvcRequestBuilders.post("/delivery/fail")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"id\":" + task.getId() + ",\"type\":\"拒收\",\"desc\":\"拒收\"}"))
                .andReturn();
        assertEquals(503, first.getResponse().getStatus());
        assertEquals("派送异常", jdbc.queryForObject(
                "SELECT status FROM delivery_tasks WHERE id=?", String.class, task.getId()));
        assertEquals("派送中", waybillStatus.get("WB8803"));

        var retry = mvc.perform(MockMvcRequestBuilders.post("/delivery/fail")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"id\":" + task.getId() + ",\"type\":\"拒收\",\"desc\":\"拒收\"}"))
                .andReturn();
        assertEquals(200, retry.getResponse().getStatus());
        assertEquals("派送异常", jdbc.queryForObject(
                "SELECT status FROM delivery_tasks WHERE id=?", String.class, task.getId()));
        assertEquals("异常", waybillStatus.get("WB8803"));

        var signAfterFail = mvc.perform(MockMvcRequestBuilders.post("/delivery/sign")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"id\":" + task.getId() + ",\"signer\":\"甲\",\"sign_way\":\"本人签收\"}"))
                .andReturn();
        assertEquals(400, signAfterFail.getResponse().getStatus());
        assertEquals("异常", waybillStatus.get("WB8803"));
    }

    private static FeignException notFound() {
        Request request = Request.create(Request.HttpMethod.GET, "/internal/waybills/by-order/0",
                Collections.emptyMap(), null, StandardCharsets.UTF_8, null);
        return new FeignException.NotFound("missing", request, null, Collections.emptyMap());
    }

    private static FeignException badRequest(String message) {
        Request request = Request.create(Request.HttpMethod.POST, "/internal/orders/0/status",
                Collections.emptyMap(), null, StandardCharsets.UTF_8, null);
        return new FeignException.BadRequest(message, request, null, Collections.emptyMap());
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

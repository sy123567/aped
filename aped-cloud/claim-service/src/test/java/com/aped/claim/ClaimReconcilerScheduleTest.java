package com.aped.claim;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

/**
 * 定时对账的调度与内部接口测试（2026-12-09）：只测调度入口与接口返回，
 * 不起 Spring、不连 MySQL/下游；ClaimStore 与 Feign 客户端全用 Mockito 替身。
 * 对账决策本身见 ClaimReconcilerTest（19 个用例）。
 */
class ClaimReconcilerScheduleTest {

    private static Claim claim(long id, long exceptionId, String status) {
        Claim c = new Claim();
        c.setId(id);
        c.setExceptionId(exceptionId);
        c.setStatus(status);
        return c;
    }

    private static Map<String, Object> exMap(String status, String waybillNo) {
        return Map.of("ok", true, "data", Map.of("status", status, "waybill_no", waybillNo));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> bodyData(ResponseEntity<?> r) {
        assertEquals(200, r.getStatusCode().value());
        Map<String, Object> body = (Map<String, Object>) r.getBody();
        assertEquals(true, body.get("ok"));
        return (Map<String, Object>) body.get("data");
    }

    @Test
    void scheduled_runsReconcileAndUpdatesLastSummary() {
        ClaimStore store = mock(ClaimStore.class);
        ExceptionClient ex = mock(ExceptionClient.class);
        BillingClient wb = mock(BillingClient.class);
        when(store.all()).thenReturn(List.of(claim(1, 7, "已赔付")));
        when(ex.get(7L)).thenReturn(exMap("待审批", "WB1001"));

        ClaimReconciler r = new ClaimReconciler(store, ex, wb);
        // 跑之前上轮汇总是空的
        assertEquals(0, r.lastSummary().scanned);
        // 定时入口就是跑一轮（@Scheduled 注解本身由 Spring 按 aped.reconcile.* 触发，这里直接调方法）
        r.scheduled();

        ClaimReconciler.Summary last = r.lastSummary();
        assertEquals(1, last.scanned);
        assertEquals(1, last.fixedPaid);
        assertTrue(last.finishedAt != null && !last.finishedAt.isBlank());
        verify(ex).updateStatus(7L, Map.of("status", "已理赔"));
    }

    @Test
    void scheduled_emptyStore_stillRecordsSummary() {
        ClaimStore store = mock(ClaimStore.class);
        when(store.all()).thenReturn(List.of());
        ClaimReconciler r = new ClaimReconciler(store, mock(ExceptionClient.class),
                mock(BillingClient.class));
        r.scheduled();
        assertEquals(0, r.lastSummary().scanned);
        assertEquals(0, r.lastSummary().fixedPaid);
        assertTrue(r.lastSummary().finishedAt != null && !r.lastSummary().finishedAt.isBlank());
    }

    @Test
    void controller_run_returnsSummary() {
        ClaimReconciler reconciler = mock(ClaimReconciler.class);
        ClaimReconciler.Summary s = new ClaimReconciler.Summary();
        s.scanned = 2;
        s.fixedPaid = 1;
        s.flagged = 1;
        s.finishedAt = "2026-12-09 12:00:00";
        when(reconciler.reconcile()).thenReturn(s);

        Map<String, Object> data = bodyData(new ReconcileController(reconciler).run());

        assertEquals(2, data.get("scanned"));
        assertEquals(1, data.get("fixedPaid"));
        assertEquals(1, data.get("flagged"));
        assertEquals("2026-12-09 12:00:00", data.get("finishedAt"));
        verify(reconciler).reconcile();
    }

    @Test
    void controller_last_returnsLastSummary() {
        ClaimReconciler reconciler = mock(ClaimReconciler.class);
        ClaimReconciler.Summary s = new ClaimReconciler.Summary();
        s.scanned = 5;
        s.fixedRejected = 2;
        s.finishedAt = "2026-12-09 12:00:00";
        when(reconciler.lastSummary()).thenReturn(s);

        Map<String, Object> data = bodyData(new ReconcileController(reconciler).last());

        assertEquals(5, data.get("scanned"));
        assertEquals(2, data.get("fixedRejected"));
        verify(reconciler).lastSummary();
    }

    @Test
    void controller_last_beforeAnyRun_returnsEmptySummary() {
        ClaimStore store = mock(ClaimStore.class);
        when(store.all()).thenReturn(List.of());
        ClaimReconciler r = new ClaimReconciler(store, mock(ExceptionClient.class),
                mock(BillingClient.class));
        Map<String, Object> data = bodyData(new ReconcileController(r).last());
        assertEquals(0, data.get("scanned"));
        assertEquals(0, data.get("fixedPaid"));
        assertEquals("", data.get("finishedAt"));
    }
}

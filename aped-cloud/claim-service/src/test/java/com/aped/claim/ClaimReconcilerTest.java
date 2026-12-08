package com.aped.claim;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.aped.claim.ClaimReconciler.Action;
import com.aped.claim.ClaimReconciler.Summary;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * 理赔对账测试（2026-12-08）：只测对账本身，不起 Spring、不连 MySQL/下游，
 * ClaimStore 与两个 Feign 客户端全用 Mockito 替身。
 */
class ClaimReconcilerTest {

    // ---------- decide 纯决策：全分支 ----------

    @ParameterizedTest(name = "理赔={0} 异常={1} 运单={2} → {3}")
    @CsvSource(value = {
            // 已赔付：异常侧没跟上就修，跟上了就不动
            "已赔付,待审批,,FIX_PAID",
            "已赔付,待处理,,FIX_PAID",
            "已赔付,已理赔,,OK",
            // 已驳回：同理
            "已驳回,待审批,,FIX_REJECTED",
            "已驳回,待处理,,OK",
            // 待审批：运单关了只上报，运单没关不动
            "待审批,待审批,已关闭,FLAG_PENDING_CLOSED",
            "待审批,待审批,已签收,OK",
            "待审批,待审批,转运中,OK",
            // 读不到异常单/运单就跳过，不瞎修
            "已赔付,,,SKIP",
            "已驳回,,,SKIP",
            "待审批,待审批,,SKIP",
    }, nullValues = "")
    void decide(String claim, String ex, String wb, Action expected) {
        assertEquals(expected, ClaimReconciler.decide(claim, ex, wb));
    }

    // ---------- reconcile 整轮：Mock 下游 ----------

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

    private static Map<String, Object> wbMap(String status) {
        return Map.of("ok", true, "data", Map.of("status", status));
    }

    private static ClaimReconciler reconciler(ClaimStore store, ExceptionClient ex, BillingClient wb) {
        return new ClaimReconciler(store, ex, wb);
    }

    @Test
    void paidClaim_exceptionNotPaid_isFixed() {
        ClaimStore store = mock(ClaimStore.class);
        ExceptionClient ex = mock(ExceptionClient.class);
        BillingClient wb = mock(BillingClient.class);
        when(store.all()).thenReturn(List.of(claim(1, 7, "已赔付")));
        when(ex.get(7L)).thenReturn(exMap("待审批", "WB1001"));

        Summary s = reconciler(store, ex, wb).reconcile();

        assertEquals(1, s.scanned);
        assertEquals(1, s.fixedPaid);
        assertEquals(0, s.flagged);
        verify(ex).updateStatus(eq(7L), eq(Map.of("status", "已理赔")));
        verify(wb, never()).getWaybill(any());
    }

    @Test
    void rejectedClaim_exceptionNotPending_isFixed() {
        ClaimStore store = mock(ClaimStore.class);
        ExceptionClient ex = mock(ExceptionClient.class);
        BillingClient wb = mock(BillingClient.class);
        when(store.all()).thenReturn(List.of(claim(2, 8, "已驳回")));
        when(ex.get(8L)).thenReturn(exMap("待审批", "WB1002"));

        Summary s = reconciler(store, ex, wb).reconcile();

        assertEquals(1, s.fixedRejected);
        verify(ex).updateStatus(eq(8L), eq(Map.of("status", "待处理")));
    }

    @Test
    void paidClaim_exceptionAlreadyPaid_noop() {
        ClaimStore store = mock(ClaimStore.class);
        ExceptionClient ex = mock(ExceptionClient.class);
        BillingClient wb = mock(BillingClient.class);
        when(store.all()).thenReturn(List.of(claim(3, 9, "已赔付")));
        when(ex.get(9L)).thenReturn(exMap("已理赔", "WB1003"));

        Summary s = reconciler(store, ex, wb).reconcile();

        assertEquals(0, s.fixedPaid);
        assertEquals(0, s.flagged);
        verify(ex, never()).updateStatus(anyLong(), any());
    }

    @Test
    void pendingClaim_waybillClosed_isFlaggedNotFixed() {
        ClaimStore store = mock(ClaimStore.class);
        ExceptionClient ex = mock(ExceptionClient.class);
        BillingClient wb = mock(BillingClient.class);
        when(store.all()).thenReturn(List.of(claim(4, 10, "待审批")));
        when(ex.get(10L)).thenReturn(exMap("待审批", "WB1004"));
        when(wb.getWaybill("WB1004")).thenReturn(wbMap("已关闭"));

        Summary s = reconciler(store, ex, wb).reconcile();

        assertEquals(1, s.flagged);
        assertEquals(0, s.fixedPaid);
        assertEquals(0, s.fixedRejected);
        assertTrue(s.flaggedClaims.get(0).contains("claim=4"));
        assertTrue(s.flaggedClaims.get(0).contains("WB1004"));
        verify(ex, never()).updateStatus(anyLong(), any());
    }

    @Test
    void pendingClaim_waybillOpen_noop() {
        ClaimStore store = mock(ClaimStore.class);
        ExceptionClient ex = mock(ExceptionClient.class);
        BillingClient wb = mock(BillingClient.class);
        when(store.all()).thenReturn(List.of(claim(5, 11, "待审批")));
        when(ex.get(11L)).thenReturn(exMap("待审批", "WB1005"));
        when(wb.getWaybill("WB1005")).thenReturn(wbMap("已签收"));

        Summary s = reconciler(store, ex, wb).reconcile();

        assertEquals(0, s.flagged);
        assertEquals(0, s.fixedPaid);
        verify(ex, never()).updateStatus(anyLong(), any());
    }

    @Test
    void exceptionUnreadable_isSkipped() {
        ClaimStore store = mock(ClaimStore.class);
        ExceptionClient ex = mock(ExceptionClient.class);
        BillingClient wb = mock(BillingClient.class);
        when(store.all()).thenReturn(List.of(claim(6, 12, "已赔付")));
        when(ex.get(12L)).thenReturn(Map.of("ok", false, "error", "异常单不存在"));

        Summary s = reconciler(store, ex, wb).reconcile();

        assertEquals(1, s.skipped);
        assertEquals(0, s.fixedPaid);
        verify(ex, never()).updateStatus(anyLong(), any());
    }

    @Test
    void exceptionServiceDown_isSkippedNotCrashed() {
        ClaimStore store = mock(ClaimStore.class);
        ExceptionClient ex = mock(ExceptionClient.class);
        BillingClient wb = mock(BillingClient.class);
        when(store.all()).thenReturn(List.of(claim(7, 13, "已赔付"), claim(8, 14, "已驳回")));
        when(ex.get(13L)).thenThrow(new RuntimeException("connect refused"));
        when(ex.get(14L)).thenReturn(exMap("待审批", "WB1006"));

        Summary s = reconciler(store, ex, wb).reconcile();

        // 下游挂了只跳过当事单，整轮继续跑完第二单
        assertEquals(1, s.skipped);
        assertEquals(1, s.fixedRejected);
        verify(ex).updateStatus(eq(14L), eq(Map.of("status", "待处理")));
    }

    @Test
    void secondRun_isIdempotent() {
        ClaimStore store = mock(ClaimStore.class);
        ExceptionClient ex = mock(ExceptionClient.class);
        BillingClient wb = mock(BillingClient.class);
        when(store.all()).thenReturn(List.of(claim(9, 15, "已赔付")));
        // 第一轮异常侧还是待审批（修一次）；第二轮已是已理赔（无事可做）
        when(ex.get(15L)).thenReturn(exMap("待审批", "WB1007"), exMap("已理赔", "WB1007"));

        ClaimReconciler r = reconciler(store, ex, wb);
        Summary first = r.reconcile();
        Summary second = r.reconcile();

        assertEquals(1, first.fixedPaid);
        assertEquals(0, second.fixedPaid);
        verify(ex).updateStatus(eq(15L), eq(Map.of("status", "已理赔")));
    }
}

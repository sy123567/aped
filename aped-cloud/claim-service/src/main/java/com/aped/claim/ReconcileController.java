package com.aped.claim;

import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 理赔对账内部接口（2026-12-08）：手动触发一轮对账 / 查看上轮汇总。
 * 只供运维与测试直接调理赔服务端口（8108）使用，不走网关；返回与 Summary.toMap 一致。
 */
@RestController
public class ReconcileController {

    private final ClaimReconciler reconciler;

    public ReconcileController(ClaimReconciler reconciler) {
        this.reconciler = reconciler;
    }

    @GetMapping("/internal/reconcile/run")
    public ResponseEntity<?> run() {
        ClaimReconciler.Summary s = reconciler.reconcile();
        return ResponseEntity.ok(Map.of("ok", true, "data", s.toMap()));
    }

    @GetMapping("/internal/reconcile/last")
    public ResponseEntity<?> last() {
        return ResponseEntity.ok(Map.of("ok", true, "data", reconciler.lastSummary().toMap()));
    }
}

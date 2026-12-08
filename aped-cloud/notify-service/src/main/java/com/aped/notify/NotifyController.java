package com.aped.notify;

import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 通知服务（全量计划新增模块，原 Node 版无对应实现，按架构文档横切设计落地）：
 * - POST /internal/notifications  各服务状态变更时写通知记录（计划矩阵：各服务 → notify，
 *                                 Feign 调用、失败不阻断主流程，容错在调用方）。
 * - GET  /notifications           通知列表（登录可见，可按关联单号过滤），新通知在前。
 * - POST /notifications/{id}/read 标记已读。
 * 接口与返回形态与内存版一致（落库版，2026-12-08）。
 */
@RestController
public class NotifyController {

    private final NotifyStore store;

    public NotifyController(NotifyStore store) {
        this.store = store;
    }

    private static ResponseEntity<Map<String, Object>> fail(String msg, HttpStatus status) {
        return ResponseEntity.status(status).body(Map.of("ok", false, "error", msg));
    }

    private static Map<String, Object> noticeJson(Notice n) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", n.getId());
        m.put("type", n.getType());
        m.put("ref_no", n.getRefNo());
        m.put("content", n.getContent());
        m.put("recipient", n.getRecipient());
        m.put("created_at", n.getCreatedAt());
        m.put("read", n.isRead());
        return m;
    }

    @PostMapping("/internal/notifications")
    public ResponseEntity<?> create(@RequestBody(required = false) Map<String, Object> b) {
        Map<String, Object> body = b == null ? Map.of() : b;
        Notice n = store.create(asString(body.get("type")), asString(body.get("ref_no")),
                asString(body.get("content")), asString(body.get("recipient")));
        return ResponseEntity.ok(Map.of("ok", true, "data", noticeJson(n)));
    }

    @GetMapping("/notifications")
    public ResponseEntity<?> list(@RequestParam(name = "ref_no", required = false) String refNo,
                                  HttpServletRequest req) {
        String role = req.getHeader("X-User-Role");
        if (role == null || role.isBlank()) return fail("未登录或登录已过期", HttpStatus.UNAUTHORIZED);
        List<Map<String, Object>> out = new ArrayList<>();
        for (Notice n : store.list(refNo)) {
            out.add(noticeJson(n));
        }
        return ResponseEntity.ok(Map.of("ok", true, "data", out));
    }

    @PostMapping("/notifications/{id}/read")
    public ResponseEntity<?> markRead(@PathVariable long id, HttpServletRequest req) {
        String role = req.getHeader("X-User-Role");
        if (role == null || role.isBlank()) return fail("未登录或登录已过期", HttpStatus.UNAUTHORIZED);
        Notice n = store.markRead(id);
        if (n == null) return fail("通知不存在", HttpStatus.NOT_FOUND);
        return ResponseEntity.ok(Map.of("ok", true, "data", noticeJson(n)));
    }

    private static String asString(Object o) {
        return o instanceof String s ? s : null;
    }
}

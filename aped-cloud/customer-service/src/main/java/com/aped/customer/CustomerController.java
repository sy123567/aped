package com.aped.customer;

import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/**
 * 客户档案子集（对应原版 services/order.js 的 /customers、/customers/:id）。
 * 身份不由本服务验签：网关（gateway-service）校验 JWT 后注入 X-User-* 请求头，
 * 本服务只按头里的角色/customer_id 做数据范围控制；无身份头一律 401。
 * 批次1 范围：只返回客户档案本体；原版附带的订单数/费用汇总与 orders/waybills/bills
 * 子列表依赖 order/billing 批次，本批次不返回（见 PROGRESS 批次1 记录）。
 * 落库版（2026-12-08）：客户档案由内存 List/Map 改为 MySQL 库（CustomerStore），
 * 接口、路径、JSON 字段、错误文案、状态码一字不动；客户数据隔离逻辑不动。
 */
@RestController
public class CustomerController {

    private final CustomerStore store;

    public CustomerController(CustomerStore store) {
        this.store = store;
    }

    private static Map<String, Object> json(Customer c) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", c.getId());
        m.put("name", c.getName());
        m.put("phone", c.getPhone());
        m.put("addr", c.getAddr());
        m.put("monthly", c.getMonthly());
        m.put("created_at", c.getCreatedAt());
        return m;
    }

    private static ResponseEntity<Map<String, Object>> fail(String msg, HttpStatus status) {
        return ResponseEntity.status(status).body(Map.of("ok", false, "error", msg));
    }

    /** 网关注入的身份；缺失返回 null。 */
    private record Identity(String role, Long customerId) {}

    private Identity identity(HttpServletRequest req) {
        String role = req.getHeader("X-User-Role");
        if (role == null || role.isBlank()) return null;
        String cid = req.getHeader("X-User-Customer-Id");
        return new Identity(role, (cid == null || cid.isBlank() || "null".equals(cid)) ? null : Long.valueOf(cid));
    }

    @GetMapping("/customers")
    public ResponseEntity<?> list(HttpServletRequest req) {
        Identity idn = identity(req);
        if (idn == null) return fail("未登录或登录已过期", HttpStatus.UNAUTHORIZED);
        List<Map<String, Object>> out = new ArrayList<>();
        for (Customer c : store.list()) {
            // 对应原版：客户角色只查到自己一行，其余角色全量
            if ("customer".equals(idn.role()) && (idn.customerId() == null || idn.customerId() != c.getId())) continue;
            out.add(json(c));
        }
        return ResponseEntity.ok(Map.of("ok", true, "data", out));
    }

    @GetMapping("/customers/{id}")
    public ResponseEntity<?> detail(@PathVariable long id, HttpServletRequest req) {
        Identity idn = identity(req);
        if (idn == null) return fail("未登录或登录已过期", HttpStatus.UNAUTHORIZED);
        if ("customer".equals(idn.role()) && (idn.customerId() == null || idn.customerId() != id)) {
            return fail("只能查看自己的账户", HttpStatus.FORBIDDEN); // 原版同文案、同状态码
        }
        Customer c = store.byId(id);
        if (c == null) return fail("客户不存在", HttpStatus.NOT_FOUND);
        return ResponseEntity.ok(Map.of("ok", true, "data", Map.of("customer", json(c))));
    }
}

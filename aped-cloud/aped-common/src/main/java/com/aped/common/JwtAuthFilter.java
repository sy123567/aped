package com.aped.common;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * 业务服务自己验 JWT，并把验签结果写成 X-User-*。
 * 客户端自带的同名头一律丢弃，直连服务端口无法伪造身份。
 * /internal/** 不走本过滤器，由 InternalAuthFilter 校验服务间令牌。
 */
public class JwtAuthFilter extends OncePerRequestFilter {

    private final JwtVerifier verifier;

    public JwtAuthFilter(JwtVerifier verifier) {
        this.verifier = verifier;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        return path.equals("/ping")
                || path.startsWith("/actuator")
                || path.startsWith("/internal/")
                || path.equals("/auth/login");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String token = "";
        String auth = request.getHeader("Authorization");
        if (auth != null && auth.startsWith("Bearer ")) token = auth.substring(7).trim();
        if (token.isEmpty()) {
            String q = request.getParameter("token");
            if (q != null) token = q;
        }
        Map<String, String> claims = verifier.verify(token);
        if (claims == null) {
            deny(response);
            return;
        }
        chain.doFilter(new VerifiedIdentityRequest(request, claims), response);
    }

    private static void deny(HttpServletResponse response) throws IOException {
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write("{\"ok\":false,\"error\":\"未登录或登录已过期\"}");
    }

    /** 剥除客户端身份头，只暴露验签后的字段。 */
    static final class VerifiedIdentityRequest extends HttpServletRequestWrapper {
        private final Map<String, String> identity = new LinkedHashMap<>();

        VerifiedIdentityRequest(HttpServletRequest request, Map<String, String> claims) {
            super(request);
            put(IdentityHeaders.USER_ID, claims.get("uid"));
            put(IdentityHeaders.USER_NAME, claims.get("sub"));
            put(IdentityHeaders.USER_ROLE, claims.get("role"));
            put(IdentityHeaders.CUSTOMER_ID, claims.get("cid"));
            put(IdentityHeaders.EMPLOYEE_ID, claims.get("eid"));
        }

        private void put(String header, String value) {
            if (value != null && !value.isBlank() && !"null".equals(value)) {
                identity.put(header, value);
            }
        }

        @Override
        public String getHeader(String name) {
            if (isIdentity(name)) return identity.get(canonical(name));
            return super.getHeader(name);
        }

        @Override
        public Enumeration<String> getHeaders(String name) {
            if (isIdentity(name)) {
                String v = identity.get(canonical(name));
                return v == null ? Collections.emptyEnumeration() : Collections.enumeration(List.of(v));
            }
            return super.getHeaders(name);
        }

        @Override
        public Enumeration<String> getHeaderNames() {
            java.util.LinkedHashSet<String> names = new java.util.LinkedHashSet<>();
            Enumeration<String> raw = super.getHeaderNames();
            while (raw.hasMoreElements()) {
                String n = raw.nextElement();
                if (!isIdentity(n)) names.add(n);
            }
            names.addAll(identity.keySet());
            return Collections.enumeration(names);
        }

        private static boolean isIdentity(String name) {
            if (name == null) return false;
            for (String h : IdentityHeaders.ALL) {
                if (h.equalsIgnoreCase(name)) return true;
            }
            return false;
        }

        private static String canonical(String name) {
            for (String h : IdentityHeaders.ALL) {
                if (h.equalsIgnoreCase(name)) return h;
            }
            return name;
        }
    }
}

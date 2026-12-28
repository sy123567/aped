package com.aped.common;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class JwtAuthFilterTest {

    private static final String SECRET = "test-secret-for-unit-test-only-32bytes!";

    @Test
    void forgedIdentityHeaderWithoutJwtIsRejected() throws Exception {
        JwtAuthFilter filter = new JwtAuthFilter(new JwtVerifier(SECRET));
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/orders");
        req.addHeader("X-User-Role", "admin");
        req.addHeader("X-User-Id", "1");
        MockHttpServletResponse res = new MockHttpServletResponse();
        filter.doFilter(req, res, new MockFilterChain());
        assertEquals(401, res.getStatus());
    }

    @Test
    void verifiedJwtOverwritesForgedHeaders() throws Exception {
        JwtAuthFilter filter = new JwtAuthFilter(new JwtVerifier(SECRET));
        String token = issue("9", "customer", "3");
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/orders");
        req.addHeader("Authorization", "Bearer " + token);
        req.addHeader("X-User-Role", "admin");
        req.addHeader("X-User-Id", "1");
        MockHttpServletResponse res = new MockHttpServletResponse();
        final String[] seen = new String[3];
        filter.doFilter(req, res, (request, response) -> {
            HttpServletRequest r = (HttpServletRequest) request;
            seen[0] = r.getHeader("X-User-Role");
            seen[1] = r.getHeader("X-User-Id");
            seen[2] = r.getHeader("X-User-Customer-Id");
        });
        assertEquals(200, res.getStatus());
        assertEquals("customer", seen[0]);
        assertEquals("9", seen[1]);
        assertEquals("3", seen[2]);
    }

    @Test
    void internalPathSkipsJwtFilter() throws Exception {
        JwtAuthFilter filter = new JwtAuthFilter(new JwtVerifier(SECRET));
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/internal/orders/1");
        MockHttpServletResponse res = new MockHttpServletResponse();
        filter.doFilter(req, res, new MockFilterChain(new HttpServlet() {
            @Override
            protected void service(HttpServletRequest req, HttpServletResponse resp) {
                resp.setStatus(204);
            }
        }));
        assertEquals(204, res.getStatus());
    }

    @Test
    void internalTokenRejectsMissingHeader() throws Exception {
        InternalAuthFilter filter = new InternalAuthFilter("internal-test-token");
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/internal/events");
        MockHttpServletResponse res = new MockHttpServletResponse();
        filter.doFilter(req, res, new MockFilterChain());
        assertEquals(401, res.getStatus());
    }

    @Test
    void pingDoesNotRequireJwt() throws Exception {
        JwtAuthFilter filter = new JwtAuthFilter(new JwtVerifier(SECRET));
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/ping");
        MockHttpServletResponse res = new MockHttpServletResponse();
        filter.doFilter(req, res, new MockFilterChain());
        assertEquals(200, res.getStatus());
        assertNull(req.getHeader("X-User-Role"));
    }

    private static String issue(String uid, String role, String cid) throws Exception {
        String header = b64("{\"alg\":\"HS256\",\"typ\":\"JWT\"}");
        long exp = Instant.now().getEpochSecond() + 3600;
        String payload = b64("{\"sub\":\"u\",\"uid\":" + uid + ",\"role\":\"" + role
                + "\",\"cid\":" + cid + ",\"eid\":null,\"exp\":" + exp + "}");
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

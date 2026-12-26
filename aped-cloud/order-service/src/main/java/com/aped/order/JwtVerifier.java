package com.aped.order;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 与 gateway / auth-service 同一套 HS256 JWT 校验。
 * 幂等作用域取这里验出的 uid，不信任请求里的 X-User-Id（该头可被直连 8101 的客户端伪造）。
 */
@Component
public class JwtVerifier {

    private final byte[] secret;

    public JwtVerifier(@Value("${aped.jwt.secret}") String secret) {
        this.secret = secret.getBytes(StandardCharsets.UTF_8);
    }

    private String sign(String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret, "HmacSHA256"));
            return Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("JWT 签名失败", e);
        }
    }

    /** 校验签名与过期；通过返回载荷，失败返回 null。 */
    public Map<String, String> verify(String token) {
        if (token == null || token.isBlank()) return null;
        String[] parts = token.split("\\.");
        if (parts.length != 3) return null;
        String data = parts[0] + "." + parts[1];
        if (!MessageDigest.isEqual(sign(data).getBytes(StandardCharsets.UTF_8),
                parts[2].getBytes(StandardCharsets.UTF_8))) {
            return null;
        }
        String payload;
        try {
            payload = new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            return null;
        }
        Map<String, String> claims = new LinkedHashMap<>();
        Matcher m = Pattern.compile("\"(\\w+)\"\\s*:\\s*(\"[^\"]*\"|null|-?\\d+)").matcher(payload);
        while (m.find()) {
            String v = m.group(2);
            if ("null".equals(v)) claims.put(m.group(1), null);
            else if (v.startsWith("\"")) claims.put(m.group(1), v.substring(1, v.length() - 1));
            else claims.put(m.group(1), v);
        }
        String exp = claims.get("exp");
        if (exp == null) return null;
        try {
            if (Instant.now().getEpochSecond() >= Long.parseLong(exp)) return null;
        } catch (NumberFormatException e) {
            return null;
        }
        return claims;
    }
}

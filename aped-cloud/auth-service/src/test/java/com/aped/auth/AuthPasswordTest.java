package com.aped.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import jakarta.servlet.http.HttpServletRequest;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

/**
 * 改密后旧 token 失效测试（2026-12-09）：只测 AuthController + JwtCodec，
 * 不起 Spring、不连 MySQL/Redis，UserStore 与 TokenRevocation 全用 Mockito 替身。
 * 覆盖 PR #1 手工验证过的两条：登出进黑名单、改密后 pwdv 变化使旧 token 失效。
 */
class AuthPasswordTest {

    private static final String SECRET = "test-secret-for-unit-test-only";

    private static UserStore.User adminUser() {
        return new UserStore.User(1L, "admin", "admin", null, null, "系统管理员", "123456");
    }

    private static AuthController controller(UserStore users, TokenRevocation rev) {
        return new AuthController(users, rev, SECRET, 12);
    }

    private static HttpServletRequest reqWithToken(String token) {
        HttpServletRequest req = mock(HttpServletRequest.class);
        when(req.getHeader("Authorization")).thenReturn("Bearer " + token);
        return req;
    }

    private static String loginToken(AuthController c, String username, String password) {
        ResponseEntity<Map<String, Object>> r =
                c.login(Map.of("username", username, "password", password));
        assertEquals(200, r.getStatusCode().value(), "登录应成功：" + username);
        @SuppressWarnings("unchecked")
        Map<String, Object> data = (Map<String, Object>) r.getBody().get("data");
        String token = (String) data.get("token");
        assertNotNull(token);
        return token;
    }

    private static int status(ResponseEntity<Map<String, Object>> r) {
        return r.getStatusCode().value();
    }

    @Test
    void login_thenMe_ok() {
        UserStore users = mock(UserStore.class);
        UserStore.User admin = adminUser();
        when(users.byUsername("admin")).thenReturn(admin);
        when(users.byId(1L)).thenReturn(admin);
        AuthController c = controller(users, mock(TokenRevocation.class));

        String token = loginToken(c, "admin", "123456");
        assertEquals(200, status(c.me(reqWithToken(token))));
        assertEquals(401, status(c.me(reqWithToken("not-a-token"))));
    }

    @Test
    void changePassword_oldTokenInvalid_newTokenWorks() {
        UserStore users = mock(UserStore.class);
        UserStore.User admin = adminUser();
        when(users.byUsername("admin")).thenReturn(admin);
        when(users.byId(1L)).thenReturn(admin);
        TokenRevocation rev = mock(TokenRevocation.class);
        AuthController c = controller(users, rev);

        String oldToken = loginToken(c, "admin", "123456");
        assertEquals(200, status(c.me(reqWithToken(oldToken))));

        // 改密：旧密码正确、新密码 6 位以上
        ResponseEntity<Map<String, Object>> changed =
                c.password(reqWithToken(oldToken),
                        Map.of("old_password", "123456", "new_password", "654321"));
        assertEquals(200, status(changed));
        assertEquals(2, admin.passwordVersion);
        verify(rev).setPwdv(1L, 2);

        // 旧 token 立即失效（pwdv 还是 1，与用户当前的 2 不符）
        assertEquals(401, status(c.me(reqWithToken(oldToken))));
        // 旧密码登不上，新密码可以；新 token 正常用
        assertEquals(401, status(c.login(Map.of("username", "admin", "password", "123456"))));
        String newToken = loginToken(c, "admin", "654321");
        assertEquals(200, status(c.me(reqWithToken(newToken))));
        assertTrue(!newToken.equals(oldToken));
    }

    @Test
    void changePassword_wrongOldPassword_rejected() {
        UserStore users = mock(UserStore.class);
        UserStore.User admin = adminUser();
        when(users.byUsername("admin")).thenReturn(admin);
        when(users.byId(1L)).thenReturn(admin);
        AuthController c = controller(users, mock(TokenRevocation.class));

        String token = loginToken(c, "admin", "123456");
        ResponseEntity<Map<String, Object>> r = c.password(reqWithToken(token),
                Map.of("old_password", "wrong-old", "new_password", "654321"));
        assertEquals(400, status(r));
        assertEquals(1, admin.passwordVersion);
        // 旧 token 仍有效（没改成）
        assertEquals(200, status(c.me(reqWithToken(token))));
    }

    @Test
    void changePassword_shortNewPassword_rejected() {
        UserStore users = mock(UserStore.class);
        UserStore.User admin = adminUser();
        when(users.byUsername("admin")).thenReturn(admin);
        when(users.byId(1L)).thenReturn(admin);
        AuthController c = controller(users, mock(TokenRevocation.class));

        String token = loginToken(c, "admin", "123456");
        ResponseEntity<Map<String, Object>> r = c.password(reqWithToken(token),
                Map.of("old_password", "123456", "new_password", "12345"));
        assertEquals(400, status(r));
        assertEquals(1, admin.passwordVersion);
        assertEquals(200, status(c.me(reqWithToken(token))));
    }

    @Test
    void logout_oldTokenRevoked() {
        UserStore users = mock(UserStore.class);
        UserStore.User admin = adminUser();
        when(users.byUsername("admin")).thenReturn(admin);
        when(users.byId(1L)).thenReturn(admin);
        // 黑名单用本地集合模拟：revoke 记入，isRevoked 照查
        Set<String> revoked = new HashSet<>();
        TokenRevocation rev = mock(TokenRevocation.class);
        doAnswer(inv -> {
            revoked.add(inv.getArgument(0));
            return null;
        }).when(rev).revoke(anyString(), anyLong());
        when(rev.isRevoked(anyString()))
                .thenAnswer(inv -> revoked.contains(inv.getArgument(0)));
        AuthController c = controller(users, rev);

        String token = loginToken(c, "admin", "123456");
        assertEquals(200, status(c.me(reqWithToken(token))));
        assertEquals(200, status(c.logout(reqWithToken(token))));
        verify(rev).revoke(anyString(), anyLong());
        // 退出后同一 token 立即失效
        assertEquals(401, status(c.me(reqWithToken(token))));
        // 退出后登出接口本身也拒绝（currentUser 已认不出该 token）
        assertEquals(401, status(c.logout(reqWithToken(token))));
    }
}

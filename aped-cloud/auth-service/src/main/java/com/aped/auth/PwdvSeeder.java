package com.aped.auth;

import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * 启动时把库里全部用户的口令版本号刷进 Redis（DB 是真源）。
 * 避免 Redis 被清空/重启后网关读不到 pwdv、改密前的旧 token 被放行。
 * 登录、改密时 AuthController 也会刷新对应用户的 pwdv，这里只是补齐启动态。
 */
@Component
public class PwdvSeeder implements ApplicationRunner {

    private final UserStore users;
    private final TokenRevocation revocation;

    public PwdvSeeder(UserStore users, TokenRevocation revocation) {
        this.users = users;
        this.revocation = revocation;
    }

    @Override
    public void run(org.springframework.boot.ApplicationArguments args) {
        users.allPwdv().forEach((uid, pwdv) -> revocation.setPwdv(uid, pwdv));
    }
}

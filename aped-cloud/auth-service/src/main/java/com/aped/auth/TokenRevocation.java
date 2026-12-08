package com.aped.auth;

import java.time.Duration;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * token 黑名单 + 口令版本号，放 Redis（2026-12-08），替代 AuthController 的内存 revoked 集：
 * - 退出登录：token 记入黑名单，TTL = token 剩余有效期，过期后 key 自动消失（原来内存集只增不减，是无界增长点）；
 * - 改密：pwdv 写 Redis，网关 GlobalFilter 读 Redis 校验，改密前的 token 在所有实例上同时失效；
 * - 多实例共享：原来各实例内存互不可见，A 实例退出、B 实例照样放行，现在不会了。
 *
 * 键：
 * - aped:auth:revoked:&lt;token&gt; = "1"，TTL 为 token 剩余秒数；
 * - aped:auth:pwdv:&lt;uid&gt; = 口令版本号（无过期，由改密/登录/启动时刷新）。
 *
 * 降级（Redis 不可用时不让登录/退出整体失败）：
 * - isRevoked 查不到 Redis 时查本地兜底集（单实例行为与原来一致）；
 * - pwdv 读不到时调用方按“未知”放行（网关侧同样逻辑），只记日志不断流。
 * 启动时从库里把全部用户的 pwdv 刷进 Redis（见 PwdvSeeder，DB 是真源），避免 Redis 被清空后旧 token 复活。
 */
@Component
public class TokenRevocation {

    static final String REVOKED_PREFIX = "aped:auth:revoked:";
    static final String PWDV_PREFIX = "aped:auth:pwdv:";

    private final StringRedisTemplate redis;

    public TokenRevocation(StringRedisTemplate redis) {
        this.redis = redis;
    }

    /** 退出登录：把 token 记入黑名单，TTL = token 剩余有效期（秒）。ttl &lt;= 0 表示已过期，不记。 */
    public void revoke(String token, long ttlSeconds) {
        if (token == null || token.isBlank() || ttlSeconds <= 0) {
            return;
        }
        try {
            redis.opsForValue().set(REVOKED_PREFIX + token, "1", Duration.ofSeconds(ttlSeconds));
        } catch (Exception e) {
            LocalFallback.revoke(token, ttlSeconds);
        }
    }

    /** 该 token 是否已退出（在黑名单里）。Redis 不可用时查本地兜底集。 */
    public boolean isRevoked(String token) {
        if (token == null || token.isBlank()) {
            return false;
        }
        try {
            Boolean hit = redis.hasKey(REVOKED_PREFIX + token);
            if (Boolean.TRUE.equals(hit)) {
                return true;
            }
        } catch (Exception e) {
            // Redis 不可用：继续查本地兜底
        }
        return LocalFallback.isRevoked(token);
    }

    /** 写某用户的当前口令版本号（改密后、登录时、启动时调用）。 */
    public void setPwdv(long uid, int pwdv) {
        try {
            redis.opsForValue().set(PWDV_PREFIX + uid, String.valueOf(pwdv));
        } catch (Exception e) {
            // 写不上也不阻塞主流程；网关读不到时按放行处理
        }
    }

    /** 读某用户的口令版本号；Redis 里没有或读失败返回 null（调用方按“未知”放行）。 */
    public Integer getPwdv(long uid) {
        try {
            String v = redis.opsForValue().get(PWDV_PREFIX + uid);
            return v == null ? null : Integer.parseInt(v);
        } catch (Exception e) {
            return null;
        }
    }

    /** Redis 不可用时的本地兜底：token → 过期毫秒时间戳，读时惰性清理过期项。 */
    static final class LocalFallback {
        private static final ConcurrentHashMap<String, Long> REVOKED = new ConcurrentHashMap<>();

        static void revoke(String token, long ttlSeconds) {
            REVOKED.put(token, System.currentTimeMillis() + ttlSeconds * 1000L);
        }

        static boolean isRevoked(String token) {
            Long exp = REVOKED.get(token);
            if (exp == null) {
                return false;
            }
            if (System.currentTimeMillis() > exp) {
                REVOKED.remove(token);
                return false;
            }
            return true;
        }
    }
}

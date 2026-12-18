package com.aped.auth;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Base64;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 账号存储（落库版，2026-12-08）：原内存 Map 改为 MySQL 库
 *（spring-boot-starter-data-jpa + MySQL，库 aped_auth，重启不丢）。
 * 对外形态不变：User 仍是 AuthController / JwtCodec 见到的同一类型，
 * id、username、role、employeeId、customerId、displayName、active、passwordVersion
 * 字段与 verify / setPassword 语义一字不动；口令仍为 PBKDF2 加盐哈希，绝不存明文。
 * 种子与原版 db.js / 原内存版完全一致，表为空时才播（已落库后重启不再播种）。
 * sessions 表对应 JWT 黑名单仍放内存（AuthController.revoked），不动。
 */
@Component
public class UserStore {

    static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    static String now() {
        return LocalDateTime.now().format(FMT);
    }

    public static class User {
        public final long id;
        public final String username;
        public final String role;
        public final Long employeeId;
        public final Long customerId;
        public final String displayName;
        public final boolean active = true;
        private String salt;
        private String pwdHash;
        /** 口令版本号：改密即 +1，此前签发的 token（pwdv 不符）全部失效（对应原版“改密删全部会话”）。 */
        public volatile int passwordVersion = 1;

        User(long id, String username, String role, Long employeeId, Long customerId,
             String displayName, String rawPassword) {
            this.id = id;
            this.username = username;
            this.role = role;
            this.employeeId = employeeId;
            this.customerId = customerId;
            this.displayName = displayName;
            setPassword(rawPassword);
        }

        /** 从库记录重建：直接沿用库里的盐与哈希，不重新哈希（重哈希会使旧口令失效）。 */
        User(long id, String username, String role, Long employeeId, Long customerId,
             String displayName, String salt, String pwdHash, int passwordVersion) {
            this.id = id;
            this.username = username;
            this.role = role;
            this.employeeId = employeeId;
            this.customerId = customerId;
            this.displayName = displayName;
            this.salt = salt;
            this.pwdHash = pwdHash;
            this.passwordVersion = passwordVersion;
        }

        void setPassword(String raw) {
            byte[] s = new byte[16];
            new SecureRandom().nextBytes(s);
            this.salt = Base64.getEncoder().encodeToString(s);
            this.pwdHash = hash(raw, s);
        }

        boolean verify(String raw) {
            if (raw == null) return false;
            String h = hash(raw, Base64.getDecoder().decode(salt));
            return MessageDigest.isEqual(h.getBytes(StandardCharsets.UTF_8),
                    pwdHash.getBytes(StandardCharsets.UTF_8));
        }

        private static String hash(String raw, byte[] salt) {
            try {
                PBEKeySpec spec = new PBEKeySpec(raw.toCharArray(), salt, 60_000, 256);
                byte[] out = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                        .generateSecret(spec).getEncoded();
                return Base64.getEncoder().encodeToString(out);
            } catch (Exception e) {
                throw new IllegalStateException("口令哈希失败", e);
            }
        }
    }

    private final UserRepository repo;

    public UserStore(UserRepository repo) {
        this.repo = repo;
        seedIfEmpty();
    }

    /**
     * 种子（与原版 db.js / 原内存版完全一致）：角色账号 admin/dispatch/courier/claims/finance/ops，
     * 客户账号 zhangsan/lisi/wangwu（绑 customers 1/2/3），初始密码统一 123456。
     * 当且仅当 users 表为空时播种；已落库后重启不再播种（改密后的口令不会被种子覆盖）。
     */
    private void seedIfEmpty() {
        if (repo.count() > 0) {
            return;
        }
        // employees 种子顺序（db.js）：S6001=1, K1001=2, K1002=3, D2001=4, C3001=5, F4001=6, O5001=7
        seed(1, "admin", "admin", null, null, "系统管理员");
        seed(2, "dispatch", "dispatcher", 4L, null, "调度员老周");
        seed(3, "courier", "courier", 2L, null, "快递员小李");
        seed(4, "claims", "claims", 5L, null, "理赔专员小陈");
        seed(5, "finance", "finance", 6L, null, "财务小赵");
        seed(6, "ops", "ops", 7L, null, "运营小孙");
        seed(7, "zhangsan", "customer", null, 1L, "张三");
        seed(8, "lisi", "customer", null, 2L, "李四");
        seed(9, "wangwu", "customer", null, 3L, "王五");
    }

    private void seed(long id, String username, String role, Long employeeId, Long customerId,
                      String displayName) {
        User u = new User(id, username, role, employeeId, customerId, displayName, "123456");
        UserRecord r = new UserRecord();
        // 注意：不要 r.setId(id)。id 是 @GeneratedValue(IDENTITY)，显式设值后 save() 走 merge，
        // 空表上 merge 不存在的行会抛 StaleObjectStateException，启动直接失败（2026-12-08 实测）。
        // 全新表上按顺序插，IDENTITY 自然就是 1–9，与原版一致。
        r.setUsername(u.username);
        r.setRole(u.role);
        r.setEmployeeId(u.employeeId);
        r.setCustomerId(u.customerId);
        r.setDisplayName(u.displayName);
        r.setSalt(u.salt);
        r.setPwdHash(u.pwdHash);
        r.setActive(true);
        r.setPasswordVersion(1);
        r.setCreatedAt(now());
        repo.save(r);
    }

    private static User toUser(UserRecord r) {
        return new User(r.getId(), r.getUsername(), r.getRole(), r.getEmployeeId(),
                r.getCustomerId(), r.getDisplayName(), r.getSalt(), r.getPwdHash(),
                r.getPasswordVersion());
    }

    public User byUsername(String username) {
        if (username == null) return null;
        return repo.findByUsername(username).map(UserStore::toUser).orElse(null);
    }

    public User byId(long id) {
        return repo.findById(id).map(UserStore::toUser).orElse(null);
    }

    /**
     * 持久化一次改密：改密后 setPassword（新盐新哈希）与 passwordVersion+1 必须落库，
     * 否则重启后旧口令复活、旧 token 复活。由 AuthController 改密成功后调用。
     */
    @Transactional
    public void save(User u) {
        UserRecord r = repo.findById(u.id).orElse(null);
        if (r == null) {
            return;
        }
        r.setSalt(u.salt);
        r.setPwdHash(u.pwdHash);
        r.setPasswordVersion(u.passwordVersion);
        repo.save(r);
    }

    /** 全部用户的口令版本号（uid → pwdv），供启动时刷进 Redis（见 PwdvSeeder）。 */
    public java.util.Map<Long, Integer> allPwdv() {
        java.util.Map<Long, Integer> out = new java.util.LinkedHashMap<>();
        for (UserRecord r : repo.findAll()) {
            out.put(r.getId(), r.getPasswordVersion());
        }
        return out;
    }
}

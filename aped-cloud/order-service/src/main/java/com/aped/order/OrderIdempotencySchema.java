package com.aped.order;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * ddl-auto=update 不会删旧唯一约束。启动时给历史行补 endpoint，并去掉
 * 仅含 (user_id, idem_key) 的旧索引，避免不同接口复用同一键时互相冲突。
 */
@Component
public class OrderIdempotencySchema implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(OrderIdempotencySchema.class);

    private final JdbcTemplate jdbc;

    public OrderIdempotencySchema(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void run(ApplicationArguments args) {
        try {
            jdbc.update("UPDATE order_idempotency SET endpoint = ? WHERE endpoint IS NULL OR endpoint = ''",
                    OrderIdempotency.ENDPOINT_CREATE_ORDER);
        } catch (Exception e) {
            log.warn("幂等表 endpoint 回填跳过: {}", e.toString());
        }
        dropIndexIfExists("uk_order_idem_user_key");
    }

    private void dropIndexIfExists(String indexName) {
        try {
            Integer n = jdbc.queryForObject(
                    """
                    SELECT COUNT(*) FROM information_schema.statistics
                     WHERE table_schema = DATABASE()
                       AND table_name = 'order_idempotency'
                       AND index_name = ?
                    """,
                    Integer.class, indexName);
            if (n != null && n > 0) {
                jdbc.execute("ALTER TABLE order_idempotency DROP INDEX " + indexName);
                log.info("已删除幂等表旧唯一索引 {}", indexName);
            }
        } catch (Exception e) {
            log.warn("删除幂等表旧唯一索引 {} 失败: {}", indexName, e.toString());
        }
    }
}

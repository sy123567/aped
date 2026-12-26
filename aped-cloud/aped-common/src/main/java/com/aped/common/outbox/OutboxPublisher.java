package com.aped.common.outbox;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Outbox 投递：短事务领取并标 SENDING，事务外等 publisher confirm，再用条件更新回写。
 * 领取锁不跨越网络等待。SENDING 超时未回写的行会回到 NEW，避免丢事件。
 */
public class OutboxPublisher {

    private static final Logger log = LoggerFactory.getLogger(OutboxPublisher.class);
    static final int MAX_ATTEMPTS = 20;
    static final long CLAIM_STALE_MS = 30_000L;

    private final JdbcTemplate jdbc;
    private final RabbitTemplate rabbit;
    private final TransactionTemplate tx;

    public OutboxPublisher(JdbcTemplate jdbc, RabbitTemplate rabbit, PlatformTransactionManager txManager) {
        this.jdbc = jdbc;
        this.rabbit = rabbit;
        this.tx = new TransactionTemplate(txManager);
    }

    @Scheduled(fixedDelayString = "${aped.outbox.poll-ms:500}")
    public void scheduled() {
        publishPending();
    }

    public void publishPending() {
        reclaimStale();
        List<Claimed> claimed = claimBatch();
        for (Claimed row : claimed) {
            try {
                sendAndWait(row);
                markSent(row);
            } catch (Exception e) {
                markFailed(row, e);
            }
        }
    }

    private void reclaimStale() {
        tx.executeWithoutResult(status -> jdbc.update("""
                UPDATE outbox_event
                   SET status = 'NEW', claimed_at_ms = NULL
                 WHERE status = 'SENDING'
                   AND claimed_at_ms IS NOT NULL
                   AND claimed_at_ms < ?
                """, System.currentTimeMillis() - CLAIM_STALE_MS));
    }

    private List<Claimed> claimBatch() {
        return tx.execute(status -> {
            List<Map<String, Object>> rows = jdbc.queryForList("""
                    SELECT id, event_id, routing_key, payload, attempts
                      FROM outbox_event
                     WHERE status = 'NEW'
                     ORDER BY id
                     LIMIT 50
                     FOR UPDATE SKIP LOCKED
                    """);
            List<Claimed> claimed = new ArrayList<>();
            long now = System.currentTimeMillis();
            for (Map<String, Object> row : rows) {
                long id = ((Number) row.get("id")).longValue();
                int n = jdbc.update("""
                        UPDATE outbox_event
                           SET status = 'SENDING', claimed_at_ms = ?
                         WHERE id = ? AND status = 'NEW'
                        """, now, id);
                if (n == 1) {
                    claimed.add(new Claimed(
                            id,
                            String.valueOf(row.get("event_id")),
                            String.valueOf(row.get("routing_key")),
                            String.valueOf(row.get("payload")),
                            ((Number) row.get("attempts")).intValue()));
                }
            }
            return claimed;
        });
    }

    private void sendAndWait(Claimed row) throws Exception {
        Message message = MessageBuilder.withBody(row.payload.getBytes(StandardCharsets.UTF_8))
                .setContentType(MessageProperties.CONTENT_TYPE_JSON)
                .setDeliveryMode(MessageDeliveryMode.PERSISTENT)
                .setMessageId(row.eventId)
                .setHeader("event_id", row.eventId)
                .build();
        CorrelationData corr = new CorrelationData(row.eventId);
        rabbit.send(RabbitTopology.EXCHANGE, row.routingKey, message, corr);
        var confirm = corr.getFuture().get(5, java.util.concurrent.TimeUnit.SECONDS);
        if (confirm == null || !confirm.isAck()) {
            throw new IllegalStateException("broker 未确认: " + (confirm == null ? "timeout" : confirm.getReason()));
        }
    }

    private void markSent(Claimed row) {
        tx.executeWithoutResult(status -> jdbc.update("""
                UPDATE outbox_event
                   SET status = 'SENT', sent_at_ms = ?, attempts = ?, claimed_at_ms = NULL
                 WHERE id = ? AND status = 'SENDING'
                """, System.currentTimeMillis(), row.attempts + 1, row.id));
    }

    private void markFailed(Claimed row, Exception e) {
        int next = row.attempts + 1;
        String nextStatus = next >= MAX_ATTEMPTS ? "FAILED" : "NEW";
        tx.executeWithoutResult(status -> jdbc.update("""
                UPDATE outbox_event
                   SET status = ?, attempts = ?, claimed_at_ms = NULL
                 WHERE id = ? AND status = 'SENDING'
                """, nextStatus, next, row.id));
        log.warn("Outbox 投递失败 eventId={} attempts={}: {}", row.eventId, next, e.toString());
    }

    private record Claimed(long id, String eventId, String routingKey, String payload, int attempts) {}
}

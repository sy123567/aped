package com.aped.common.outbox;

import java.nio.charset.StandardCharsets;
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
import org.springframework.transaction.annotation.Transactional;

/**
 * 把 NEW 状态的 outbox 行投到 RabbitMQ。publisher confirm 成功才标 SENT；
 * 失败累加 attempts，超过上限进 FAILED，由人工或后续补偿处理。
 */
public class OutboxPublisher {

    private static final Logger log = LoggerFactory.getLogger(OutboxPublisher.class);
    static final int MAX_ATTEMPTS = 20;

    private final JdbcTemplate jdbc;
    private final RabbitTemplate rabbit;

    public OutboxPublisher(JdbcTemplate jdbc, RabbitTemplate rabbit) {
        this.jdbc = jdbc;
        this.rabbit = rabbit;
    }

    @Scheduled(fixedDelayString = "${aped.outbox.poll-ms:500}")
    public void scheduled() {
        publishPending();
    }

    @Transactional
    public void publishPending() {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT id, event_id, routing_key, payload, attempts
                  FROM outbox_event
                 WHERE status = 'NEW'
                 ORDER BY id
                 LIMIT 50
                 FOR UPDATE SKIP LOCKED
                """);
        for (Map<String, Object> row : rows) {
            long id = ((Number) row.get("id")).longValue();
            String eventId = String.valueOf(row.get("event_id"));
            String routingKey = String.valueOf(row.get("routing_key"));
            String payload = String.valueOf(row.get("payload"));
            int attempts = ((Number) row.get("attempts")).intValue();
            try {
                Message message = MessageBuilder.withBody(payload.getBytes(StandardCharsets.UTF_8))
                        .setContentType(MessageProperties.CONTENT_TYPE_JSON)
                        .setDeliveryMode(MessageDeliveryMode.PERSISTENT)
                        .setMessageId(eventId)
                        .setHeader("event_id", eventId)
                        .build();
                CorrelationData corr = new CorrelationData(eventId);
                rabbit.send(RabbitTopology.EXCHANGE, routingKey, message, corr);
                var confirm = corr.getFuture().get(5, java.util.concurrent.TimeUnit.SECONDS);
                if (confirm == null || !confirm.isAck()) {
                    throw new IllegalStateException("broker 未确认: " + (confirm == null ? "timeout" : confirm.getReason()));
                }
                jdbc.update("UPDATE outbox_event SET status='SENT', sent_at_ms=?, attempts=? WHERE id=?",
                        System.currentTimeMillis(), attempts + 1, id);
            } catch (Exception e) {
                int next = attempts + 1;
                String status = next >= MAX_ATTEMPTS ? "FAILED" : "NEW";
                jdbc.update("UPDATE outbox_event SET status=?, attempts=? WHERE id=?", status, next, id);
                log.warn("Outbox 投递失败 eventId={} attempts={}: {}", eventId, next, e.toString());
            }
        }
    }
}

package com.aped.common.outbox;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * 业务事务内写入 outbox。提交后再尝试立刻投递；失败留给调度重试，主流程不丢事件。
 */
public class OutboxWriter {

    public static final String RK_TRACK = "track.event";
    public static final String RK_NOTIFY = "notify.create";

    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;
    private final OutboxPublisher publisher;

    public OutboxWriter(JdbcTemplate jdbc, ObjectMapper mapper, OutboxPublisher publisher) {
        this.jdbc = jdbc;
        this.mapper = mapper;
        this.publisher = publisher;
    }

    public String enqueueTrack(String waybillNo, String orderNo, String node, String descText) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("waybill_no", waybillNo == null ? "" : waybillNo);
        payload.put("order_no", orderNo);
        payload.put("node", node);
        payload.put("desc_text", descText);
        return enqueue(RK_TRACK, payload);
    }

    public String enqueueNotify(String type, String refNo, String content, String recipient) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("type", type);
        payload.put("ref_no", refNo);
        payload.put("content", content);
        payload.put("recipient", recipient);
        return enqueue(RK_NOTIFY, payload);
    }

    public String enqueue(String routingKey, Map<String, Object> payload) {
        String eventId = UUID.randomUUID().toString();
        String json;
        try {
            json = mapper.writeValueAsString(payload);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Outbox 序列化失败", e);
        }
        jdbc.update("""
                INSERT INTO outbox_event (event_id, routing_key, payload, status, attempts, created_at_ms)
                VALUES (?, ?, ?, 'NEW', 0, ?)
                """, eventId, routingKey, json, System.currentTimeMillis());
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    publisher.publishPending();
                }
            });
        } else {
            publisher.publishPending();
        }
        return eventId;
    }
}

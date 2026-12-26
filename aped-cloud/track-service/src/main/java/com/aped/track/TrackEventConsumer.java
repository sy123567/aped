package com.aped.track;

import com.aped.common.outbox.RabbitTopology;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** 消费轨迹事件；同一 event_id 只落一行。失败抛出让容器重试，耗尽后进死信。 */
@Component
@ConditionalOnProperty(name = "aped.rabbit.consume", havingValue = "true")
public class TrackEventConsumer {

    private static final Logger log = LoggerFactory.getLogger(TrackEventConsumer.class);

    private final TrackStore store;
    private final EventRepository repo;
    private final ObjectMapper mapper;

    public TrackEventConsumer(TrackStore store, EventRepository repo, ObjectMapper mapper) {
        this.store = store;
        this.repo = repo;
        this.mapper = mapper;
    }

    @RabbitListener(queues = RabbitTopology.TRACK_QUEUE)
    @Transactional
    public void onMessage(Message message) throws Exception {
        String eventId = message.getMessageProperties().getMessageId();
        if (eventId == null) {
            Object h = message.getMessageProperties().getHeader("event_id");
            eventId = h == null ? null : String.valueOf(h);
        }
        if (eventId != null && repo.existsByEventId(eventId)) {
            return;
        }
        Map<String, Object> body = mapper.readValue(message.getBody(), new TypeReference<>() {});
        store.addEvent(
                str(body.get("waybill_no")),
                str(body.get("order_no")),
                str(body.get("node")),
                str(body.get("desc_text")),
                eventId);
        log.info("轨迹已落库 eventId={} node={}", eventId, body.get("node"));
    }

    private static String str(Object o) {
        return o == null ? null : String.valueOf(o);
    }
}

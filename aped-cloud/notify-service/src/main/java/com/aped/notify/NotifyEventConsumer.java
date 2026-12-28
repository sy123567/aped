package com.aped.notify;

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

/** 消费通知事件；同一 event_id 只落一行。 */
@Component
@ConditionalOnProperty(name = "aped.rabbit.consume", havingValue = "true")
public class NotifyEventConsumer {

    private static final Logger log = LoggerFactory.getLogger(NotifyEventConsumer.class);

    private final NotifyStore store;
    private final NoticeRepository repo;
    private final ObjectMapper mapper;

    public NotifyEventConsumer(NotifyStore store, NoticeRepository repo, ObjectMapper mapper) {
        this.store = store;
        this.repo = repo;
        this.mapper = mapper;
    }

    @RabbitListener(queues = RabbitTopology.NOTIFY_QUEUE)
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
        store.create(str(body.get("type")), str(body.get("ref_no")), str(body.get("content")),
                str(body.get("recipient")), eventId);
        log.info("通知已落库 eventId={} type={}", eventId, body.get("type"));
    }

    private static String str(Object o) {
        return o == null ? null : String.valueOf(o);
    }
}

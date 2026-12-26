package com.aped.order;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.aped.common.outbox.OutboxWriter;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;

@SpringBootTest
@TestPropertySource(properties = {
        "aped.outbox.enabled=true",
        "spring.rabbitmq.username=aped",
        "spring.rabbitmq.password=aped123"
})
class OutboxPublisherTest {

    @Autowired
    OutboxWriter outbox;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void enqueueThenPublishMarksSent() throws Exception {
        jdbc.update("DELETE FROM outbox_event");
        String eventId = outbox.enqueueTrack("", "SO26122600000001", "下单受理", "测试");
        // afterCommit / 立即投递后再给调度一点时间
        boolean sent = false;
        for (int i = 0; i < 20; i++) {
            String status = jdbc.queryForObject(
                    "SELECT status FROM outbox_event WHERE event_id = ?", String.class, eventId);
            if ("SENT".equals(status)) {
                sent = true;
                break;
            }
            Thread.sleep(250);
        }
        assertTrue(sent, "outbox 应在 Rabbit confirm 后标 SENT");
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM outbox_event WHERE event_id = ?", Integer.class, eventId);
        assertEquals(1, n);
    }
}

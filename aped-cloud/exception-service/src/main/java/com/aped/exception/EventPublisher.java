package com.aped.exception;

import com.aped.common.outbox.OutboxWriter;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * 轨迹写入本地 outbox，由 RabbitMQ 投递到 track-service。
 * 读路径仍走 track Feign；track 不可用时返回 null，由调用方降级读本地日志。
 */
@Component
public class EventPublisher {

    private static final Logger log = LoggerFactory.getLogger(EventPublisher.class);

    private final TrackClient trackClient;
    private final OutboxWriter outbox;

    public EventPublisher(TrackClient trackClient, ObjectProvider<OutboxWriter> outbox) {
        this.trackClient = trackClient;
        this.outbox = outbox.getIfAvailable();
    }

    public void publish(String waybillNo, String node, String descText) {
        if (outbox == null) {
            throw new IllegalStateException("Outbox 未启用，无法可靠写轨迹");
        }
        outbox.enqueueTrack(waybillNo, null, node, descText);
    }

    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> trackEventsOf(String waybillNo) {
        try {
            Map<String, Object> resp = trackClient.listEvents(waybillNo);
            if (resp != null && Boolean.TRUE.equals(resp.get("ok")) && resp.get("data") instanceof List<?> l) {
                return (List<Map<String, Object>>) l;
            }
        } catch (Exception e) {
            log.warn("读取 track 轨迹失败，将降级本地日志: {}", e.toString());
        }
        return null;
    }
}

package com.aped.common.outbox;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** 轨迹 / 通知共用的交换机、队列、死信。生产者与消费者都会声明，保证任一侧先启动也能用。 */
@Configuration
public class RabbitTopology {

    public static final String EXCHANGE = "aped.events";
    public static final String DLX = "aped.events.dlx";
    public static final String TRACK_QUEUE = "aped.track.events";
    public static final String NOTIFY_QUEUE = "aped.notify.events";
    public static final String TRACK_DLQ = "aped.track.events.dlq";
    public static final String NOTIFY_DLQ = "aped.notify.events.dlq";

    @Bean
    public TopicExchange apedEventsExchange() {
        return new TopicExchange(EXCHANGE, true, false);
    }

    @Bean
    public TopicExchange apedEventsDlx() {
        return new TopicExchange(DLX, true, false);
    }

    @Bean
    public Queue trackQueue() {
        return QueueBuilder.durable(TRACK_QUEUE)
                .deadLetterExchange(DLX)
                .deadLetterRoutingKey("track.dead")
                .build();
    }

    @Bean
    public Queue notifyQueue() {
        return QueueBuilder.durable(NOTIFY_QUEUE)
                .deadLetterExchange(DLX)
                .deadLetterRoutingKey("notify.dead")
                .build();
    }

    @Bean
    public Queue trackDlq() {
        return QueueBuilder.durable(TRACK_DLQ).build();
    }

    @Bean
    public Queue notifyDlq() {
        return QueueBuilder.durable(NOTIFY_DLQ).build();
    }

    @Bean
    public Binding trackBinding() {
        return BindingBuilder.bind(trackQueue()).to(apedEventsExchange()).with(OutboxWriter.RK_TRACK);
    }

    @Bean
    public Binding notifyBinding() {
        return BindingBuilder.bind(notifyQueue()).to(apedEventsExchange()).with(OutboxWriter.RK_NOTIFY);
    }

    @Bean
    public Binding trackDlqBinding() {
        return BindingBuilder.bind(trackDlq()).to(apedEventsDlx()).with("track.dead");
    }

    @Bean
    public Binding notifyDlqBinding() {
        return BindingBuilder.bind(notifyDlq()).to(apedEventsDlx()).with("notify.dead");
    }
}

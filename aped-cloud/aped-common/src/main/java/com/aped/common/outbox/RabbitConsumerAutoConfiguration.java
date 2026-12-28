package com.aped.common.outbox;

import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Import;

/** 消费者侧声明同一套交换机/队列。track / notify 打开 aped.rabbit.consume=true。 */
@AutoConfiguration
@ConditionalOnClass(ConnectionFactory.class)
@ConditionalOnProperty(name = "aped.rabbit.consume", havingValue = "true")
@Import(RabbitTopology.class)
public class RabbitConsumerAutoConfiguration {
}

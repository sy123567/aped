package com.aped.common.outbox;

import com.fasterxml.jackson.databind.ObjectMapper;
import javax.sql.DataSource;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigureAfter;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.amqp.RabbitAutoConfiguration;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;

/** 生产者：本地 outbox + Rabbit confirm 投递。aped.outbox.enabled=true 时生效。 */
@AutoConfiguration
@AutoConfigureAfter({DataSourceAutoConfiguration.class, RabbitAutoConfiguration.class})
@ConditionalOnClass({JdbcTemplate.class, RabbitTemplate.class})
@ConditionalOnProperty(name = "aped.outbox.enabled", havingValue = "true")
@ConditionalOnBean({DataSource.class, RabbitTemplate.class})
@EnableScheduling
@Import(RabbitTopology.class)
public class OutboxAutoConfiguration {

    @Bean
    public OutboxPublisher outboxPublisher(JdbcTemplate jdbc, RabbitTemplate rabbit,
                                           org.springframework.transaction.PlatformTransactionManager txManager) {
        rabbit.setMandatory(true);
        return new OutboxPublisher(jdbc, rabbit, txManager);
    }

    @Bean
    public OutboxWriter outboxWriter(JdbcTemplate jdbc, ObjectMapper mapper, OutboxPublisher publisher) {
        return new OutboxWriter(jdbc, mapper, publisher);
    }
}

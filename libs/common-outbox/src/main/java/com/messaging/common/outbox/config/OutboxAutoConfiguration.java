package com.messaging.common.outbox.config;

import com.messaging.common.outbox.OutboxProperties;
import com.messaging.common.outbox.OutboxRelay;
import javax.sql.DataSource;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Starts the relay when {@code messaging.outbox.enabled=true}. Expects String key/value serializers on the
 * auto-configured {@code KafkaTemplate} (Spring Boot's default); payloads are already JSON text.
 */
@AutoConfiguration
@EnableConfigurationProperties(OutboxProperties.class)
@ConditionalOnProperty(prefix = "messaging.outbox", name = "enabled", havingValue = "true")
public class OutboxAutoConfiguration {

    @Bean
    public OutboxRelay outboxRelay(DataSource dataSource, PlatformTransactionManager transactionManager,
                                   KafkaTemplate<String, String> kafkaTemplate, OutboxProperties properties) {
        return new OutboxRelay(JdbcClient.create(dataSource), new TransactionTemplate(transactionManager),
                kafkaTemplate, properties);
    }
}

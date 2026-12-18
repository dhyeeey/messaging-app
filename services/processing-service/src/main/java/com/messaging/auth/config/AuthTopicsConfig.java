package com.messaging.auth.config;

import com.messaging.common.kafka.Topics;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaAdmin;

/**
 * Declares the topics processing-service produces. Spring Boot's KafkaAdmin creates missing topics at startup.
 */
@Configuration(proxyBeanMethods = false)
@Profile("!migrate")
class AuthTopicsConfig {

    @Bean
    KafkaAdmin.NewTopics authTopics(
            @Value("${messaging.kafka.topics.revocation-partitions}") int partitions,
            @Value("${messaging.kafka.topics.replicas}") int replicas) {
        return new KafkaAdmin.NewTopics(
                TopicBuilder.name(Topics.AUTH_SESSION_REVOKED).partitions(partitions).replicas(replicas).build());
    }
}

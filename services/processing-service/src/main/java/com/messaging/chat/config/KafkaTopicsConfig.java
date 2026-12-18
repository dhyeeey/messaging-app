package com.messaging.chat.config;

import com.messaging.common.kafka.Topics;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaAdmin;

/**
 * Declares the topics processing-service consumes. Spring Boot's KafkaAdmin creates missing topics at startup
 * (and only ever increases partition counts), so no separate topic-creation step is needed.
 */
@Configuration(proxyBeanMethods = false)
@Profile("!migrate")
class KafkaTopicsConfig {

    @Bean
    KafkaAdmin.NewTopics chatTopics(
            @Value("${messaging.kafka.topics.inbound-partitions}") int inboundPartitions,
            @Value("${messaging.kafka.topics.dlq-partitions}") int dlqPartitions,
            @Value("${messaging.kafka.topics.replicas}") int replicas) {
        return new KafkaAdmin.NewTopics(
                TopicBuilder.name(Topics.CHAT_MESSAGES_INBOUND).partitions(inboundPartitions).replicas(replicas).build(),
                TopicBuilder.name(Topics.dlq(Topics.CHAT_MESSAGES_INBOUND)).partitions(dlqPartitions).replicas(replicas).build(),
                TopicBuilder.name(Topics.CHAT_RECEIPTS_INBOUND).partitions(inboundPartitions).replicas(replicas).build(),
                TopicBuilder.name(Topics.dlq(Topics.CHAT_RECEIPTS_INBOUND)).partitions(dlqPartitions).replicas(replicas).build());
    }
}

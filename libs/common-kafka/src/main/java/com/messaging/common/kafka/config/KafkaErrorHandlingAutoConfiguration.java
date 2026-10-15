package com.messaging.common.kafka.config;

import com.messaging.common.kafka.NonRetryableRecordException;
import com.messaging.common.kafka.Topics;
import org.apache.kafka.common.TopicPartition;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.CommonErrorHandler;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;

/**
 * Error handling for every {@code @KafkaListener}: three retries one second apart, then the record goes to
 * {@code <topic>.dlq} with Spring Kafka's exception headers (class, message, stack trace, original offset).
 * {@link NonRetryableRecordException} skips the retries. Boot's listener container factory picks up this
 * {@link CommonErrorHandler}.
 */
@AutoConfiguration
public class KafkaErrorHandlingAutoConfiguration {

    private static final long RETRY_INTERVAL_MS = 1000L;
    private static final long MAX_RETRIES = 3L;

    @Bean
    @ConditionalOnMissingBean(CommonErrorHandler.class)
    public DefaultErrorHandler kafkaErrorHandler(KafkaTemplate<String, String> kafkaTemplate) {
        // Partition -1 lets the producer choose: DLQ topics have fewer partitions than the inbound topics.
        DeadLetterPublishingRecoverer recoverer = new DeadLetterPublishingRecoverer(kafkaTemplate,
                (record, exception) -> new TopicPartition(Topics.dlq(record.topic()), -1));
        DefaultErrorHandler handler = new DefaultErrorHandler(recoverer,
                new FixedBackOff(RETRY_INTERVAL_MS, MAX_RETRIES));
        handler.addNotRetryableExceptions(NonRetryableRecordException.class);
        return handler;
    }
}

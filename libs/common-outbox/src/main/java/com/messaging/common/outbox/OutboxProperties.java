package com.messaging.common.outbox;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * @param enabled      start the relay (keep false in the {@code migrate} profile)
 * @param table        schema-qualified outbox table, e.g. {@code identity.outbox_events}
 * @param batchSize    rows claimed per transaction
 * @param pollInterval wait between polls when the outbox is empty
 * @param retention    how long published rows are kept before deletion
 */
@ConfigurationProperties("messaging.outbox")
public record OutboxProperties(
        @DefaultValue("false") boolean enabled,
        String table,
        @DefaultValue("100") int batchSize,
        @DefaultValue("500ms") Duration pollInterval,
        @DefaultValue("1d") Duration retention) {
}

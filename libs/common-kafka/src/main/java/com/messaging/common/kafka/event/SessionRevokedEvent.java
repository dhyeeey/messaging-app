package com.messaging.common.kafka.event;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Value of {@code auth.session.revoked} records (key = userId). Schema:
 * {@code contracts/src/main/resources/schemas/events/auth.session.revoked.v1.schema.json}.
 * Delivered at least once; consumers must tolerate duplicates.
 */
public record SessionRevokedEvent(
        UUID eventId,
        UUID userId,
        List<UUID> sessionIds,
        String reason,
        Instant occurredAt) {

    public static final String TYPE = "SESSION_REVOKED";
}

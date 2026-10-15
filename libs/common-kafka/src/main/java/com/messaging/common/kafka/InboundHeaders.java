package com.messaging.common.kafka;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.apache.kafka.common.header.Header;
import org.apache.kafka.common.header.Headers;

/**
 * The {@link MessagingHeaders} of an inbound record. {@code traceId} is optional; everything else is
 * required, and a record without it cannot be attributed or answered.
 */
public record InboundHeaders(UUID userId, String deviceId, String gatewayId, String connId, String traceId) {

    /** @throws NonRetryableRecordException if a required header is missing or {@code userId} is not a UUID */
    public static InboundHeaders from(Headers headers) {
        String userId = required(headers, MessagingHeaders.USER_ID);
        UUID parsedUserId;
        try {
            parsedUserId = UUID.fromString(userId);
        } catch (IllegalArgumentException e) {
            throw new NonRetryableRecordException("Header userId is not a UUID", e);
        }
        return new InboundHeaders(parsedUserId,
                required(headers, MessagingHeaders.DEVICE_ID),
                required(headers, MessagingHeaders.GATEWAY_ID),
                required(headers, MessagingHeaders.CONN_ID),
                optional(headers, MessagingHeaders.TRACE_ID));
    }

    private static String required(Headers headers, String name) {
        String value = optional(headers, name);
        if (value == null || value.isBlank()) {
            throw new NonRetryableRecordException("Missing header " + name);
        }
        return value;
    }

    private static String optional(Headers headers, String name) {
        Header header = headers.lastHeader(name);
        return header == null || header.value() == null
                ? null
                : new String(header.value(), StandardCharsets.UTF_8);
    }
}

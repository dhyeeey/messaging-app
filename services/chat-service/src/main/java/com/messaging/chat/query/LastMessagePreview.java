package com.messaging.chat.query;

import com.messaging.chat.domain.MessageType;
import java.time.Instant;
import java.util.UUID;
import tools.jackson.databind.JsonNode;

/**
 * The newest message the member may see, trimmed for the conversation list (D52).
 *
 * @param text    the start of a TEXT body (at most 160 characters); null for other types and for deleted
 *                messages
 * @param payload SYSTEM payload (event, actorId, ...) so clients can render "X added Y"; null otherwise
 */
public record LastMessagePreview(
        UUID id,
        long seq,
        UUID senderId,
        MessageType type,
        String text,
        JsonNode payload,
        Instant sentAt,
        boolean edited,
        boolean deleted) {
}

package com.messaging.chat.domain;

import java.io.Serializable;
import java.util.UUID;

public record MessageReactionId(UUID conversationId, UUID messageId, UUID userId, String emoji)
        implements Serializable {
}

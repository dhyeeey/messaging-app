package com.messaging.chat.domain;

import java.io.Serializable;
import java.util.UUID;

public record ConversationMemberId(UUID conversationId, UUID userId) implements Serializable {
}

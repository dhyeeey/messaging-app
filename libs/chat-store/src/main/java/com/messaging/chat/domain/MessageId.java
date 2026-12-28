package com.messaging.chat.domain;

import java.io.Serializable;
import java.util.UUID;

/** Composite key of {@link Message}; component names match its {@code @Id} fields. */
public record MessageId(UUID conversationId, UUID messageId) implements Serializable {
}

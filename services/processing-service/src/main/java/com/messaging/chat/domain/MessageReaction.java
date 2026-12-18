package com.messaging.chat.domain;

import com.messaging.chat.persistence.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(schema = "chat", name = "message_reactions")
@IdClass(MessageReactionId.class)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MessageReaction extends BaseEntity<MessageReactionId> {

    @Id
    @Column(name = "conversation_id")
    private UUID conversationId;

    @Id
    @Column(name = "message_id")
    private UUID messageId;

    @Id
    @Column(name = "user_id")
    private UUID userId;

    @Id
    @Column(length = 32)
    private String emoji;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public MessageReaction(UUID conversationId, UUID messageId, UUID userId, String emoji, Instant now) {
        this.conversationId = conversationId;
        this.messageId = messageId;
        this.userId = userId;
        this.emoji = emoji;
        this.createdAt = now;
    }

    @Override
    public MessageReactionId getId() {
        return new MessageReactionId(conversationId, messageId, userId, emoji);
    }
}

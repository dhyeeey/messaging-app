package com.messaging.chat.domain;

import com.messaging.chat.persistence.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * A message. {@code seq} is its gapless position in the conversation; {@code modSeq} is the conversation
 * event sequence of its latest change (create, edit, delete, reaction) and drives incremental sync.
 */
@Entity
@Table(schema = "chat", name = "messages")
@IdClass(MessageId.class)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Message extends BaseEntity<MessageId> {

    @Id
    @Column(name = "conversation_id")
    private UUID conversationId;

    @Id
    @Column(name = "id")
    private UUID messageId;

    @Column(nullable = false, updatable = false)
    private long seq;

    @Column(name = "mod_seq", nullable = false)
    private long modSeq;

    @Column(name = "sender_id", nullable = false, updatable = false)
    private UUID senderId;

    @Column(name = "client_msg_id", nullable = false, updatable = false)
    private UUID clientMsgId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16, updatable = false)
    private MessageType type;

    @Column(columnDefinition = "text")
    private String body;

    /** Type-specific extras (e.g. system event details). Attachments live in their own table. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private Map<String, Object> payload;

    @Column(name = "reply_to_message_id", updatable = false)
    private UUID replyToMessageId;

    @Column(name = "forwarded_from_conversation_id", updatable = false)
    private UUID forwardedFromConversationId;

    @Column(name = "forwarded_from_message_id", updatable = false)
    private UUID forwardedFromMessageId;

    @Column(name = "sent_at", nullable = false, updatable = false)
    private Instant sentAt;

    @Column(name = "edited_at")
    private Instant editedAt;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    @Version
    @Column(nullable = false)
    private int version;

    @Builder
    private Message(UUID conversationId, UUID messageId, long seq, UUID senderId, UUID clientMsgId,
                    MessageType type, String body, Map<String, Object> payload, UUID replyToMessageId,
                    UUID forwardedFromConversationId, UUID forwardedFromMessageId, Instant sentAt) {
        this.conversationId = conversationId;
        this.messageId = messageId;
        this.seq = seq;
        this.modSeq = seq;
        this.senderId = senderId;
        this.clientMsgId = clientMsgId;
        this.type = type;
        this.body = body;
        this.payload = payload;
        this.replyToMessageId = replyToMessageId;
        this.forwardedFromConversationId = forwardedFromConversationId;
        this.forwardedFromMessageId = forwardedFromMessageId;
        this.sentAt = sentAt;
    }

    @Override
    public MessageId getId() {
        return new MessageId(conversationId, messageId);
    }

    public boolean isDeleted() {
        return deletedAt != null;
    }

    public void edit(String newBody, long eventSeq, Instant now) {
        this.body = newBody;
        this.editedAt = now;
        this.modSeq = eventSeq;
    }

    /** Delete for everyone: content is wiped, the row stays as a tombstone so sync can propagate it. */
    public void deleteForEveryone(long eventSeq, Instant now) {
        this.body = null;
        this.payload = null;
        this.deletedAt = now;
        this.modSeq = eventSeq;
    }

    public void touch(long eventSeq) {
        this.modSeq = eventSeq;
    }
}

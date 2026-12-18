package com.messaging.chat.domain;

import com.messaging.chat.persistence.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * {@code lastSeq} and {@code lastEventSeq} are only ever advanced with native atomic UPDATEs
 * (see {@link ConversationRepository}); they are read-only for Hibernate so a dirty entity can never
 * overwrite a newer counter.
 */
@Entity
@Table(schema = "chat", name = "conversations")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Conversation extends BaseEntity<UUID> {

    @Id
    private UUID id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16, updatable = false)
    private ConversationType type;

    @Setter
    @Column(length = 128)
    private String title;

    /** {@code min(userA):max(userB)} for DIRECT conversations, null otherwise. */
    @Column(name = "direct_key", length = 73, updatable = false)
    private String directKey;

    @Column(name = "created_by", nullable = false, updatable = false)
    private UUID createdBy;

    @Column(name = "last_seq", nullable = false, insertable = false, updatable = false)
    private long lastSeq;

    @Column(name = "last_event_seq", nullable = false, insertable = false, updatable = false)
    private long lastEventSeq;

    @Column(name = "last_message_id", insertable = false, updatable = false)
    private UUID lastMessageId;

    @Column(name = "last_message_at", insertable = false, updatable = false)
    private Instant lastMessageAt;

    @Column(name = "last_sender_id", insertable = false, updatable = false)
    private UUID lastSenderId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Setter
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    private Conversation(UUID id, ConversationType type, String title, String directKey, UUID createdBy,
                         Instant now) {
        this.id = id;
        this.type = type;
        this.title = title;
        this.directKey = directKey;
        this.createdBy = createdBy;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public static Conversation direct(UUID id, UUID creator, UUID peer, Instant now) {
        return new Conversation(id, ConversationType.DIRECT, null, directKey(creator, peer), creator, now);
    }

    public static Conversation group(UUID id, ConversationType type, String title, UUID creator, Instant now) {
        if (type == ConversationType.DIRECT) {
            throw new IllegalArgumentException("Use direct() for DIRECT conversations");
        }
        return new Conversation(id, type, title, null, creator, now);
    }

    public static String directKey(UUID a, UUID b) {
        String x = a.toString();
        String y = b.toString();
        return x.compareTo(y) <= 0 ? x + ":" + y : y + ":" + x;
    }
}

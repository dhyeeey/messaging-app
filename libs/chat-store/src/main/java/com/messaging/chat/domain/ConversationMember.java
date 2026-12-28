package com.messaging.chat.domain;

import com.messaging.chat.persistence.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Membership plus per-member cursors. The member sees messages with {@code seq > joinedSeq} and, once
 * left, {@code seq <= leftSeq}. Delivered/read cursors only move forward and are updated with native
 * {@code GREATEST(...)} UPDATEs, so Hibernate treats them as read-only.
 */
@Entity
@Table(schema = "chat", name = "conversation_members")
@IdClass(ConversationMemberId.class)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ConversationMember extends BaseEntity<ConversationMemberId> {

    @Id
    @Column(name = "conversation_id")
    private UUID conversationId;

    @Id
    @Column(name = "user_id")
    private UUID userId;

    @Setter
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private MemberRole role;

    @Column(name = "last_delivered_seq", nullable = false, insertable = false, updatable = false)
    private long lastDeliveredSeq;

    @Column(name = "last_read_seq", nullable = false, insertable = false, updatable = false)
    private long lastReadSeq;

    @Column(name = "joined_seq", nullable = false)
    private long joinedSeq;

    @Column(name = "left_seq")
    private Long leftSeq;

    @Setter
    @Column(name = "muted_until")
    private Instant mutedUntil;

    @Column(name = "joined_at", nullable = false)
    private Instant joinedAt;

    @Column(name = "left_at")
    private Instant leftAt;

    @Setter
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public ConversationMember(UUID conversationId, UUID userId, MemberRole role, long joinedSeq, Instant now) {
        this.conversationId = conversationId;
        this.userId = userId;
        this.role = role;
        this.joinedSeq = joinedSeq;
        this.joinedAt = now;
        this.updatedAt = now;
    }

    @Override
    public ConversationMemberId getId() {
        return new ConversationMemberId(conversationId, userId);
    }

    public boolean isActive() {
        return leftSeq == null;
    }

    public boolean canSee(long seq) {
        return seq > joinedSeq && (leftSeq == null || seq <= leftSeq);
    }

    public void leave(long atSeq, Instant now) {
        this.leftSeq = atSeq;
        this.leftAt = now;
        this.updatedAt = now;
    }

    public void rejoin(long atSeq, MemberRole newRole, Instant now) {
        this.joinedSeq = atSeq;
        this.leftSeq = null;
        this.leftAt = null;
        this.role = newRole;
        this.joinedAt = now;
        this.updatedAt = now;
    }
}

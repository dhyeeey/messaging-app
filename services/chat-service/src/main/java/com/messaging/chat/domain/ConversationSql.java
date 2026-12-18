package com.messaging.chat.domain;

import static com.messaging.chat.jooq.Tables.CONVERSATIONS;
import static com.messaging.chat.jooq.Tables.CONVERSATION_MEMBERS;
import static com.messaging.chat.jooq.Tables.MESSAGES;

import com.messaging.chat.jooq.tables.ConversationMembers;
import com.messaging.chat.jooq.tables.Conversations;
import com.messaging.chat.jooq.tables.Messages;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.UUID;
import org.jooq.DSLContext;
import org.jooq.Record1;
import org.jooq.Record2;
import org.jooq.Record3;
import org.jooq.impl.DSL;
import org.jooq.impl.SQLDataType;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Atomic counter and cursor SQL for {@code chat.conversations} / {@code chat.conversation_members}.
 * JPA entities stay on Spring Data; these updates must run in the same transaction and see flushed rows.
 */
@Component
public class ConversationSql {

    private final DSLContext dsl;
    private final EntityManager entityManager;

    ConversationSql(DSLContext dsl, EntityManager entityManager) {
        this.dsl = dsl;
        this.entityManager = entityManager;
    }

    /**
     * Atomically takes the next message position. The row lock taken by the UPDATE is held until the
     * surrounding transaction commits, which keeps {@code seq} gapless and ordered per conversation.
     */
    @Transactional
    public SeqAllocation allocateMessageSeq(UUID conversationId, UUID messageId, UUID senderId, Instant sentAt) {
        flushPersistence();
        Conversations c = CONVERSATIONS;
        OffsetDateTime at = utc(sentAt);
        Record2<Long, Long> row = dsl.update(c)
                .set(c.LAST_SEQ, c.LAST_SEQ.plus(1))
                .set(c.LAST_EVENT_SEQ, c.LAST_EVENT_SEQ.plus(1))
                .set(c.LAST_MESSAGE_ID, messageId)
                .set(c.LAST_MESSAGE_AT, at)
                .set(c.LAST_SENDER_ID, senderId)
                .set(c.UPDATED_AT, at)
                .where(c.ID.eq(conversationId))
                .returningResult(c.LAST_SEQ, c.LAST_EVENT_SEQ)
                .fetchOne();
        if (row == null || row.value1() == null || row.value2() == null) {
            throw new IllegalStateException("Conversation not found: " + conversationId);
        }
        return new SeqAllocation(row.value1(), row.value2());
    }

    /** Takes the next event position for a non-message change (edit, delete, reaction, membership). */
    @Transactional
    public long allocateEventSeq(UUID conversationId, Instant now) {
        flushPersistence();
        Conversations c = CONVERSATIONS;
        Record1<Long> row = dsl.update(c)
                .set(c.LAST_EVENT_SEQ, c.LAST_EVENT_SEQ.plus(1))
                .set(c.UPDATED_AT, utc(now))
                .where(c.ID.eq(conversationId))
                .returningResult(c.LAST_EVENT_SEQ)
                .fetchOne();
        if (row == null || row.value1() == null) {
            throw new IllegalStateException("Conversation not found: " + conversationId);
        }
        return row.value1();
    }

    /**
     * Points {@code last_message_*} at the newest non-deleted message (or clears them). {@code last_seq} is
     * unchanged so positions stay gapless after a soft-delete (D18).
     */
    @Transactional
    public void refreshLastVisibleMessage(UUID conversationId, Instant now) {
        flushPersistence();
        Conversations c = CONVERSATIONS;
        Messages m = MESSAGES;
        Record3<UUID, OffsetDateTime, UUID> latest = dsl.select(m.ID, m.SENT_AT, m.SENDER_ID)
                .from(m)
                .where(m.CONVERSATION_ID.eq(conversationId).and(m.DELETED_AT.isNull()))
                .orderBy(m.SEQ.desc())
                .limit(1)
                .fetchOne();
        OffsetDateTime at = utc(now);
        if (latest == null) {
            dsl.update(c)
                    .set(c.LAST_MESSAGE_ID, (UUID) null)
                    .set(c.LAST_MESSAGE_AT, (OffsetDateTime) null)
                    .set(c.LAST_SENDER_ID, (UUID) null)
                    .set(c.UPDATED_AT, at)
                    .where(c.ID.eq(conversationId))
                    .execute();
            return;
        }
        dsl.update(c)
                .set(c.LAST_MESSAGE_ID, latest.value1())
                .set(c.LAST_MESSAGE_AT, latest.value2())
                .set(c.LAST_SENDER_ID, latest.value3())
                .set(c.UPDATED_AT, at)
                .where(c.ID.eq(conversationId))
                .execute();
    }

    /**
     * Moves read/delivered cursors up to {@code seq} for users who just joined, so messages from before
     * their join (which they cannot see) do not count as unread.
     */
    @Transactional
    public int raiseCursorsTo(UUID conversationId, Collection<UUID> userIds, long seq) {
        if (userIds == null || userIds.isEmpty()) {
            return 0;
        }
        flushPersistence();
        ConversationMembers m = CONVERSATION_MEMBERS;
        return dsl.update(m)
                .set(m.LAST_READ_SEQ, DSL.greatest(m.LAST_READ_SEQ, DSL.val(seq, SQLDataType.BIGINT)))
                .set(m.LAST_DELIVERED_SEQ, DSL.greatest(m.LAST_DELIVERED_SEQ, DSL.val(seq, SQLDataType.BIGINT)))
                .where(m.CONVERSATION_ID.eq(conversationId).and(m.USER_ID.in(userIds)))
                .execute();
    }

    /** Cursors only move forward; returns 0 when the cursor was already at or past {@code seq}. */
    @Transactional
    public int advanceDelivered(UUID conversationId, UUID userId, long seq, Instant now) {
        flushPersistence();
        ConversationMembers m = CONVERSATION_MEMBERS;
        return dsl.update(m)
                .set(m.LAST_DELIVERED_SEQ, seq)
                .set(m.UPDATED_AT, utc(now))
                .where(m.CONVERSATION_ID.eq(conversationId)
                        .and(m.USER_ID.eq(userId))
                        .and(m.LAST_DELIVERED_SEQ.lt(seq)))
                .execute();
    }

    /** Reading implies delivery, so both cursors advance. */
    @Transactional
    public int advanceRead(UUID conversationId, UUID userId, long seq, Instant now) {
        flushPersistence();
        ConversationMembers m = CONVERSATION_MEMBERS;
        return dsl.update(m)
                .set(m.LAST_READ_SEQ, seq)
                .set(m.LAST_DELIVERED_SEQ, DSL.greatest(m.LAST_DELIVERED_SEQ, DSL.val(seq, SQLDataType.BIGINT)))
                .set(m.UPDATED_AT, utc(now))
                .where(m.CONVERSATION_ID.eq(conversationId)
                        .and(m.USER_ID.eq(userId))
                        .and(m.LAST_READ_SEQ.lt(seq)))
                .execute();
    }

    private void flushPersistence() {
        entityManager.flush();
    }

    private static OffsetDateTime utc(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }
}

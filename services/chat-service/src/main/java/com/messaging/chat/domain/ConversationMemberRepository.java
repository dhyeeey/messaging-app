package com.messaging.chat.domain;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface ConversationMemberRepository extends JpaRepository<ConversationMember, ConversationMemberId> {

    List<ConversationMember> findByUserIdAndLeftSeqIsNull(UUID userId);

    List<ConversationMember> findByConversationIdAndLeftSeqIsNull(UUID conversationId);

    @Query("select m.userId from ConversationMember m where m.conversationId = :conversationId and m.leftSeq is null")
    List<UUID> findActiveUserIds(@Param("conversationId") UUID conversationId);

    boolean existsByConversationIdAndUserIdAndLeftSeqIsNull(UUID conversationId, UUID userId);

    List<ConversationMember> findByConversationId(UUID conversationId);

    /**
     * Moves read/delivered cursors up to {@code seq} for users who just joined, so messages from before
     * their join (which they cannot see) do not count as unread.
     */
    @Transactional
    @Modifying(flushAutomatically = true)
    @Query(value = """
            UPDATE chat.conversation_members
            SET last_read_seq = GREATEST(last_read_seq, :seq),
                last_delivered_seq = GREATEST(last_delivered_seq, :seq)
            WHERE conversation_id = :conversationId AND user_id IN (:userIds)
            """, nativeQuery = true)
    int raiseCursorsTo(@Param("conversationId") UUID conversationId, @Param("userIds") Collection<UUID> userIds,
                       @Param("seq") long seq);

    /** Cursors only move forward; returns 0 when the cursor was already at or past {@code seq}. */
    @Transactional
    @Modifying
    @Query(value = """
            UPDATE chat.conversation_members
            SET last_delivered_seq = :seq, updated_at = :now
            WHERE conversation_id = :conversationId AND user_id = :userId AND last_delivered_seq < :seq
            """, nativeQuery = true)
    int advanceDelivered(@Param("conversationId") UUID conversationId, @Param("userId") UUID userId,
                         @Param("seq") long seq, @Param("now") Instant now);

    /** Reading implies delivery, so both cursors advance. */
    @Transactional
    @Modifying
    @Query(value = """
            UPDATE chat.conversation_members
            SET last_read_seq = :seq,
                last_delivered_seq = GREATEST(last_delivered_seq, :seq),
                updated_at = :now
            WHERE conversation_id = :conversationId AND user_id = :userId AND last_read_seq < :seq
            """, nativeQuery = true)
    int advanceRead(@Param("conversationId") UUID conversationId, @Param("userId") UUID userId,
                    @Param("seq") long seq, @Param("now") Instant now);
}

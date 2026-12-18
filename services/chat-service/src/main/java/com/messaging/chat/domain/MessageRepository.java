package com.messaging.chat.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Read queries take explicit {@code seq} bounds so callers always clamp to the member's visible range
 * {@code (joinedSeq, leftSeq]} (D32) in SQL rather than filtering pages afterwards.
 */
public interface MessageRepository extends JpaRepository<Message, MessageId> {

    /** Idempotency lookup for a retried send. */
    Optional<Message> findByConversationIdAndSenderIdAndClientMsgId(UUID conversationId, UUID senderId,
                                                                    UUID clientMsgId);

    /** History page going backwards: {@code minSeq < seq < beforeSeq}, newest first. Soft-deleted rows are omitted. */
    @Query("""
            select m from Message m
            where m.conversationId = :conversationId and m.deletedAt is null
              and m.seq > :minSeq and m.seq < :beforeSeq
            order by m.seq desc
            """)
    List<Message> pageBefore(@Param("conversationId") UUID conversationId, @Param("minSeq") long minSeq,
                             @Param("beforeSeq") long beforeSeq, Limit limit);

    /** History page going forwards: {@code afterSeq < seq <= maxSeq}, oldest first. Soft-deleted rows are omitted. */
    @Query("""
            select m from Message m
            where m.conversationId = :conversationId and m.deletedAt is null
              and m.seq > :afterSeq and m.seq <= :maxSeq
            order by m.seq asc
            """)
    List<Message> pageAfter(@Param("conversationId") UUID conversationId, @Param("afterSeq") long afterSeq,
                            @Param("maxSeq") long maxSeq, Limit limit);

    /** Incremental sync: messages created or changed after {@code afterModSeq}, within the visible range. */
    @Query("""
            select m from Message m
            where m.conversationId = :conversationId and m.modSeq > :afterModSeq
              and m.seq > :minSeq and m.seq <= :maxSeq
            order by m.modSeq asc
            """)
    List<Message> changesAfter(@Param("conversationId") UUID conversationId, @Param("afterModSeq") long afterModSeq,
                               @Param("minSeq") long minSeq, @Param("maxSeq") long maxSeq, Limit limit);
}

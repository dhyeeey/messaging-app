package com.messaging.chat.domain;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface ConversationRepository extends JpaRepository<Conversation, UUID> {

    Optional<Conversation> findByDirectKey(String directKey);

    List<Conversation> findByIdIn(Collection<UUID> ids);

    /** Serializes membership and settings changes of one conversation. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Conversation c where c.id = :id")
    Optional<Conversation> findForUpdate(@Param("id") UUID id);

    /**
     * Atomically takes the next message position. The row lock taken by the UPDATE is held until the
     * surrounding transaction commits, which keeps {@code seq} gapless and ordered per conversation.
     * Must run inside the transaction that inserts the message.
     */
    @Transactional
    @Query(value = """
            UPDATE chat.conversations
            SET last_seq = last_seq + 1,
                last_event_seq = last_event_seq + 1,
                last_message_id = :messageId,
                last_message_at = :sentAt,
                last_sender_id = :senderId,
                updated_at = :sentAt
            WHERE id = :conversationId
            RETURNING last_seq AS "seq", last_event_seq AS "eventSeq"
            """, nativeQuery = true)
    SeqAllocation allocateMessageSeq(@Param("conversationId") UUID conversationId,
                                     @Param("messageId") UUID messageId,
                                     @Param("senderId") UUID senderId,
                                     @Param("sentAt") Instant sentAt);

    /** Takes the next event position for a non-message change (edit, delete, reaction, membership). */
    @Transactional
    @Query(value = """
            UPDATE chat.conversations
            SET last_event_seq = last_event_seq + 1,
                updated_at = :now
            WHERE id = :conversationId
            RETURNING last_event_seq
            """, nativeQuery = true)
    long allocateEventSeq(@Param("conversationId") UUID conversationId, @Param("now") Instant now);
}

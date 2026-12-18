package com.messaging.chat.domain;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ConversationMemberRepository extends JpaRepository<ConversationMember, ConversationMemberId> {

    List<ConversationMember> findByUserIdAndLeftSeqIsNull(UUID userId);

    List<ConversationMember> findByConversationIdAndLeftSeqIsNull(UUID conversationId);

    @Query("select m.userId from ConversationMember m where m.conversationId = :conversationId and m.leftSeq is null")
    List<UUID> findActiveUserIds(@Param("conversationId") UUID conversationId);

    boolean existsByConversationIdAndUserIdAndLeftSeqIsNull(UUID conversationId, UUID userId);

    List<ConversationMember> findByConversationId(UUID conversationId);
}

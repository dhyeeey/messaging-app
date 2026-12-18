package com.messaging.chat.domain;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MessageReactionRepository extends JpaRepository<MessageReaction, MessageReactionId> {

    List<MessageReaction> findByConversationIdAndMessageIdIn(UUID conversationId, Collection<UUID> messageIds);
}

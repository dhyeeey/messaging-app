package com.messaging.chat.domain;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AttachmentRepository extends JpaRepository<Attachment, UUID> {

    List<Attachment> findByConversationIdAndMessageIdIn(UUID conversationId, Collection<UUID> messageIds);
}

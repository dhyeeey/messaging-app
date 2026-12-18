package com.messaging.chat.conversation;

import com.messaging.chat.domain.ConversationRepository;
import com.messaging.chat.domain.ConversationSql;
import com.messaging.chat.domain.Message;
import com.messaging.chat.domain.MessageRepository;
import com.messaging.chat.domain.MessageType;
import com.messaging.chat.domain.SeqAllocation;
import com.messaging.common.core.id.IdGenerator;
import java.time.Instant;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Writes SYSTEM messages for group and membership changes. They take a {@code seq} like user messages,
 * so members who were offline see the change in history and sync (D19).
 */
@Component
public class SystemMessages {

    private final ConversationRepository conversations;
    private final ConversationSql conversationSql;
    private final MessageRepository messages;
    private final IdGenerator ids;

    SystemMessages(ConversationRepository conversations, ConversationSql conversationSql, MessageRepository messages,
                   IdGenerator ids) {
        this.conversations = conversations;
        this.conversationSql = conversationSql;
        this.messages = messages;
        this.ids = ids;
    }

    /** Appends the message and returns its {@code seq}. Runs inside the caller's transaction. */
    @Transactional(propagation = Propagation.MANDATORY)
    public long append(UUID conversationId, UUID actorId, SystemEvent event, Map<String, Object> details,
                       Instant now) {
        // The SQL UPDATE below must see a conversation and members persisted earlier in this transaction.
        conversations.flush();
        UUID messageId = ids.newId();
        SeqAllocation allocation = conversationSql.allocateMessageSeq(conversationId, messageId, actorId, now);

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("event", event.name());
        payload.put("actorId", actorId.toString());
        payload.putAll(details);

        Message message = Message.builder()
                .conversationId(conversationId)
                .messageId(messageId)
                .seq(allocation.seq())
                .senderId(actorId)
                .clientMsgId(ids.newId())
                .type(MessageType.SYSTEM)
                .payload(payload)
                .sentAt(now)
                .build();
        message.touch(allocation.eventSeq());
        messages.save(message);
        return allocation.seq();
    }

    public static List<String> ids(Collection<UUID> userIds) {
        return userIds.stream().map(UUID::toString).toList();
    }
}

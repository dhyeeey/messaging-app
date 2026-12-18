package com.messaging.chat.query;

import com.messaging.chat.domain.Message;
import com.messaging.chat.domain.MessageType;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * A message in history or sync. Soft-deleted rows are omitted from history; {@code /changes} and
 * {@code msg.deleted} still carry tombstones ({@code deletedAt} set, no body or payload) so clients can
 * remove bubbles they already held (D61).
 */
public record MessageView(
        UUID id,
        UUID conversationId,
        long seq,
        long modSeq,
        UUID senderId,
        UUID clientMsgId,
        MessageType type,
        String body,
        Map<String, Object> payload,
        UUID replyToMessageId,
        UUID forwardedFromConversationId,
        UUID forwardedFromMessageId,
        Instant sentAt,
        Instant editedAt,
        Instant deletedAt) {

    public static MessageView of(Message m) {
        return new MessageView(m.getMessageId(), m.getConversationId(), m.getSeq(), m.getModSeq(), m.getSenderId(),
                m.getClientMsgId(), m.getType(), m.getBody(), m.getPayload(), m.getReplyToMessageId(),
                m.getForwardedFromConversationId(), m.getForwardedFromMessageId(), m.getSentAt(), m.getEditedAt(),
                m.getDeletedAt());
    }
}

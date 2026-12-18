package com.messaging.common.kafka.command;

import java.util.List;
import java.util.UUID;

/**
 * Value of {@code chat.messages.inbound} records (key = conversationId). Schema:
 * {@code contracts/src/main/resources/schemas/kafka/chat.messages.inbound.v1.schema.json}.
 */
public record InboundMessageCommand(
        String op,
        String frameId,
        UUID clientMsgId,
        UUID conversationId,
        String type,
        String body,
        UUID replyToMessageId,
        List<UUID> uploadIds,
        UUID messageId) {

    public static final String OP_SEND = "msg.send";
    public static final String OP_DELETE = "msg.delete";

    /** Send constructor: no {@code messageId}. */
    public InboundMessageCommand(String op, String frameId, UUID clientMsgId, UUID conversationId, String type,
                                 String body, UUID replyToMessageId, List<UUID> uploadIds) {
        this(op, frameId, clientMsgId, conversationId, type, body, replyToMessageId, uploadIds, null);
    }

    /** Delete constructor: only conversation and target message. */
    public static InboundMessageCommand delete(String frameId, UUID conversationId, UUID messageId) {
        return new InboundMessageCommand(OP_DELETE, frameId, null, conversationId, null, null, null, null, messageId);
    }
}

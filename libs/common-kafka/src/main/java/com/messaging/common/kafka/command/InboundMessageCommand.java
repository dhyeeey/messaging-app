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
        List<UUID> uploadIds) {

    public static final String OP_SEND = "msg.send";
}

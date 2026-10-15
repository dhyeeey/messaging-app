package com.messaging.common.kafka.command;

import java.util.UUID;

/**
 * Value of {@code chat.receipts.inbound} records (key = conversationId). Schema:
 * {@code contracts/src/main/resources/schemas/kafka/chat.receipts.inbound.v1.schema.json}.
 */
public record InboundReceiptCommand(String op, UUID conversationId, long seq) {

    public static final String OP_DELIVERED = "receipt.delivered";
    public static final String OP_READ = "receipt.read";
}

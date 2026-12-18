package com.messaging.common.kafka;

/**
 * Kafka topic names shared by producers and consumers. See docs/architecture/05-message-flow.md.
 */
public final class Topics {

    /** msg.send / msg.edit / msg.delete from ws-gateway; key = conversationId. */
    public static final String CHAT_MESSAGES_INBOUND = "chat.messages.inbound";

    /** receipt.delivered / receipt.read from ws-gateway; key = conversationId. */
    public static final String CHAT_RECEIPTS_INBOUND = "chat.receipts.inbound";

    /** Session revocations from processing-service; each ws-gateway pod consumes with its own group. */
    public static final String AUTH_SESSION_REVOKED = "auth.session.revoked";

    public static final String DLQ_SUFFIX = ".dlq";

    private Topics() {
    }

    public static String dlq(String topic) {
        return topic + DLQ_SUFFIX;
    }
}

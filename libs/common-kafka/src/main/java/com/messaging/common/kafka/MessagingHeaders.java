package com.messaging.common.kafka;

/**
 * Kafka header names set by ws-gateway on {@code chat.messages.inbound} and {@code chat.receipts.inbound}
 * records. Values are UTF-8 strings. Identity comes only from these headers (the gateway authenticated the
 * socket), never from the record value.
 */
public final class MessagingHeaders {

    public static final String USER_ID = "userId";
    public static final String DEVICE_ID = "deviceId";
    /** Pod that holds the sender's socket; the ack is published to {@code gw:{gatewayId}}. */
    public static final String GATEWAY_ID = "gatewayId";
    /** The sender's connection on that gateway; the ack targets it and {@code msg.new} skips it. */
    public static final String CONN_ID = "connId";
    public static final String TRACE_ID = "traceId";

    private MessagingHeaders() {
    }
}

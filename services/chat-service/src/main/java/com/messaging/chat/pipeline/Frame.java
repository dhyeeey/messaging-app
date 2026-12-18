package com.messaging.chat.pipeline;

/**
 * WebSocket frame envelope {@code {v, t, id, ts, d}} (contracts schemas/ws/envelope.schema.json), built by the
 * worker and handed to the gateway unchanged.
 */
public record Frame(int v, String t, String id, long ts, Object d) {

    static final int VERSION = 1;

    static final String MSG_ACK = "msg.ack";
    static final String MSG_NEW = "msg.new";
    static final String MSG_DELETED = "msg.deleted";
    static final String RECEIPT_UPDATE = "receipt.update";
    static final String ERROR = "error";
}

package com.messaging.chat.pipeline;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.UUID;

/** {@code d} payloads of server-to-client frames; schemas under contracts {@code schemas/ws/}. */
final class FramePayloads {

    private FramePayloads() {
    }

    record MsgAck(String frameId, UUID clientMsgId, UUID conversationId, UUID messageId, long seq,
                  Instant sentAt) {
    }

    record ReceiptUpdate(UUID conversationId, UUID userId, long deliveredSeq, long readSeq) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    record Error(String code, String message, String frameId, UUID clientMsgId, UUID conversationId) {
    }
}

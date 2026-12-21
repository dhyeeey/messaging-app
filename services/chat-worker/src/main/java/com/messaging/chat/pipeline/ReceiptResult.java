package com.messaging.chat.pipeline;

import java.util.List;
import java.util.UUID;

/** A member's cursors after a receipt moved one of them, and the active members to tell. */
record ReceiptResult(UUID conversationId, UUID userId, long deliveredSeq, long readSeq, List<UUID> memberIds) {
}

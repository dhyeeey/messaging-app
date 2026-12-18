package com.messaging.chat.pipeline;

import com.messaging.chat.domain.Message;
import java.util.List;
import java.util.UUID;

/**
 * A soft-deleted message and the active members to notify.
 *
 * @param alreadyDeleted the row was already a tombstone; {@code msg.deleted} is re-fan out (idempotent retry)
 */
record DeleteResult(Message message, List<UUID> memberIds, boolean alreadyDeleted) {
}

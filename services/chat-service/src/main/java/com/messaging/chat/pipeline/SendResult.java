package com.messaging.chat.pipeline;

import com.messaging.chat.domain.Message;
import java.util.List;
import java.util.UUID;

/**
 * A stored message and the active members to deliver it to.
 *
 * @param duplicate the message already existed (retried send); it is acked and delivered again (D24)
 */
record SendResult(Message message, List<UUID> memberIds, boolean duplicate) {
}

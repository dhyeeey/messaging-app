package com.messaging.chat.query;

import com.messaging.chat.domain.ConversationType;
import com.messaging.chat.domain.MemberRole;
import java.time.Instant;
import java.util.UUID;

/**
 * A conversation as seen by one member. For former members ({@code active == false}) the last-message
 * fields and {@code lastSeq} stop at what they could see ({@code leftSeq}).
 *
 * @param peerUserId         the other user of a DIRECT conversation, null for groups
 * @param unreadCount        visible messages after the member's read cursor
 * @param lastMessagePreview the newest visible message, null when the member can see none (D52)
 */
public record ConversationView(
        UUID id,
        ConversationType type,
        String title,
        UUID peerUserId,
        long lastSeq,
        long lastEventSeq,
        UUID lastMessageId,
        Instant lastMessageAt,
        UUID lastSenderId,
        Instant createdAt,
        Instant updatedAt,
        MemberRole myRole,
        boolean active,
        long joinedSeq,
        Long leftSeq,
        long lastReadSeq,
        long lastDeliveredSeq,
        long unreadCount,
        Instant mutedUntil,
        LastMessagePreview lastMessagePreview) {
}

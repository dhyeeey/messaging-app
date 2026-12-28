package com.messaging.chat.conversation;

import java.util.UUID;

/** Published inside the transaction that changed who is an active member; handled after commit. */
public record MembershipChanged(UUID conversationId) {
}

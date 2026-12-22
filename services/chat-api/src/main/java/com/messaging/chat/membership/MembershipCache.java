package com.messaging.chat.membership;

import java.util.Set;
import java.util.UUID;

/**
 * Active member ids per conversation, kept in Valkey for services without database access: the
 * gateway uses it to authorize and fan out typing. The worker reads recipients from the database under the
 * conversation lock instead.
 */
public interface MembershipCache {

    /** Active members, rebuilt from the database on a cache miss. */
    Set<UUID> members(UUID conversationId);

    /** Replaces the cached set with the committed state. Called after every membership change. */
    void refresh(UUID conversationId);
}

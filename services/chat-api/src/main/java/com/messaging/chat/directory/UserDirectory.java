package com.messaging.chat.directory;

import java.util.Set;
import java.util.UUID;

/** Existence checks against the user directory owned by auth-service (chat never reads identity tables). */
public interface UserDirectory {

    /**
     * Fails with 404 {@code USER_NOT_FOUND} if any id is unknown, or 503 {@code USER_DIRECTORY_UNAVAILABLE}
     * if the directory cannot be reached. Never call inside a database transaction.
     */
    void requireExisting(Set<UUID> userIds);
}

package com.messaging.chat.directory;

import java.util.Set;
import java.util.UUID;

/** The identity module checks participants before the conversation transaction starts. */
public interface UserDirectory {

    /** Fails with 404 USER_NOT_FOUND if any requested user is unknown. */
    void requireExisting(Set<UUID> userIds);
}

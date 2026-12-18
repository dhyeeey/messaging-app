package com.messaging.auth.directory;

import com.messaging.auth.identity.UserRepository;
import com.messaging.chat.directory.UserDirectory;
import com.messaging.common.web.error.ApiException;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/** Check participants without fetching credentials or calling our own HTTP API. */
@Component
class LocalUserDirectory implements UserDirectory {

    private final UserRepository users;

    LocalUserDirectory(UserRepository users) {
        this.users = users;
    }

    @Override
    public void requireExisting(Set<UUID> userIds) {
        if (userIds.size() > 200) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "TOO_MANY_USERS", "At most 200 users per request.");
        }
        if (!userIds.isEmpty() && users.countByIdIn(userIds) != userIds.size()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "USER_NOT_FOUND", "Unknown user ids.");
        }
    }
}

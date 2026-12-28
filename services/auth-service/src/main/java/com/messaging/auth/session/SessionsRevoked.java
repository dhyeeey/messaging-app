package com.messaging.auth.session;

import java.util.List;
import java.util.UUID;

/** In-process event, handled after commit to deny the sessions' access tokens immediately. */
public record SessionsRevoked(List<UUID> sessionIds) {
}

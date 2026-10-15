package com.messaging.common.security;

import java.util.UUID;

/**
 * The authenticated caller, taken from the access token: {@code sub} (user), {@code sid} (device session)
 * and {@code did} (device). Declare it as a controller method parameter to receive it.
 */
public record CurrentUser(UUID userId, UUID sessionId, UUID deviceId) {
}

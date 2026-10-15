package com.messaging.common.security;

import java.time.Duration;
import java.util.UUID;

/**
 * Sessions revoked before their access tokens expire. Entries only need to live as long as an access token,
 * after which the token is rejected for being expired anyway.
 */
public interface SessionDenylist {

    void deny(UUID sessionId, Duration ttl);

    boolean isDenied(UUID sessionId);
}

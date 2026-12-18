package com.messaging.gateway.revocation;

import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * Reads the session denylist {@code auth:deny:{sid}} that processing-service writes on logout and revocation.
 * Fail-open like the HTTP services: a Valkey outage must not lock everyone out, and open sockets of revoked
 * sessions are still closed by {@link SessionRevokedListener}.
 */
@Component
public class DenylistReader {

    private static final Logger log = LoggerFactory.getLogger(DenylistReader.class);
    private static final String KEY_PREFIX = "auth:deny:";

    private final StringRedisTemplate redis;

    DenylistReader(StringRedisTemplate redis) {
        this.redis = redis;
    }

    public boolean isDenied(UUID sessionId) {
        try {
            return Boolean.TRUE.equals(redis.hasKey(KEY_PREFIX + sessionId));
        } catch (RuntimeException e) {
            log.warn("Denylist check failed, allowing session: {}", e.getMessage());
            return false;
        }
    }
}

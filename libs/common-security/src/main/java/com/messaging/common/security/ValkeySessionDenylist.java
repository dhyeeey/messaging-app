package com.messaging.common.security;

import java.time.Duration;
import java.util.UUID;
import org.springframework.data.redis.core.StringRedisTemplate;

/** Stores denied session ids as {@code auth:deny:{sid}} keys with a TTL. */
public class ValkeySessionDenylist implements SessionDenylist {

    private static final String KEY_PREFIX = "auth:deny:";

    private final StringRedisTemplate redis;

    public ValkeySessionDenylist(StringRedisTemplate redis) {
        this.redis = redis;
    }

    @Override
    public void deny(UUID sessionId, Duration ttl) {
        redis.opsForValue().set(KEY_PREFIX + sessionId, "1", ttl);
    }

    @Override
    public boolean isDenied(UUID sessionId) {
        return Boolean.TRUE.equals(redis.hasKey(KEY_PREFIX + sessionId));
    }
}

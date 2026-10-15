package com.messaging.chat.membership;

import com.messaging.chat.config.ChatProperties;
import com.messaging.chat.domain.ConversationMemberRepository;
import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * Valkey set {@code conv:members:{conversationId}}. The braces are a hash tag, so the temporary key used
 * for an atomic replace lives in the same cluster slot and can be renamed over the real one.
 * <p>
 * Write-through ({@link #refresh}) overwrites with {@code RENAME}; a rebuild after a miss only fills an
 * empty slot with {@code RENAMENX}, so a slow rebuild can never overwrite a newer write-through. If Valkey
 * fails during a write-through the key is deleted so the next reader rebuilds it from the database.
 */
@Component
class ValkeyMembershipCache implements MembershipCache {

    private static final Logger log = LoggerFactory.getLogger(ValkeyMembershipCache.class);

    private final StringRedisTemplate redis;
    private final ConversationMemberRepository members;
    private final Duration ttl;

    ValkeyMembershipCache(StringRedisTemplate redis, ConversationMemberRepository members,
                          ChatProperties properties) {
        this.redis = redis;
        this.members = members;
        this.ttl = properties.membershipCacheTtl();
    }

    static String key(UUID conversationId) {
        return "conv:members:{" + conversationId + "}";
    }

    @Override
    public Set<UUID> members(UUID conversationId) {
        try {
            Set<String> cached = redis.opsForSet().members(key(conversationId));
            if (cached != null && !cached.isEmpty()) {
                return cached.stream().map(UUID::fromString).collect(Collectors.toSet());
            }
        } catch (RuntimeException e) {
            log.warn("Membership cache read failed for {}; using the database", conversationId, e);
            return loadActive(conversationId);
        }
        Set<UUID> active = loadActive(conversationId);
        try {
            replace(conversationId, active, false);
        } catch (RuntimeException e) {
            log.warn("Membership cache rebuild failed for {}", conversationId, e);
        }
        return active;
    }

    @Override
    public void refresh(UUID conversationId) {
        try {
            replace(conversationId, loadActive(conversationId), true);
        } catch (RuntimeException e) {
            log.warn("Membership cache write failed for {}; invalidating", conversationId, e);
            try {
                redis.delete(key(conversationId));
            } catch (RuntimeException ignored) {
                // Valkey is down; the TTL bounds how long a stale set can live.
            }
        }
    }

    private Set<UUID> loadActive(UUID conversationId) {
        return new HashSet<>(members.findActiveUserIds(conversationId));
    }

    private void replace(UUID conversationId, Set<UUID> userIds, boolean overwrite) {
        String key = key(conversationId);
        if (userIds.isEmpty()) {
            if (overwrite) {
                redis.delete(key);
            }
            return;
        }
        String tmp = key + ":tmp:" + UUID.randomUUID();
        List<String> values = userIds.stream().map(UUID::toString).toList();
        redis.opsForSet().add(tmp, values.toArray(String[]::new));
        redis.expire(tmp, ttl);
        if (overwrite) {
            redis.rename(tmp, key);
        } else if (!Boolean.TRUE.equals(redis.renameIfAbsent(tmp, key))) {
            redis.delete(tmp);
        }
    }
}

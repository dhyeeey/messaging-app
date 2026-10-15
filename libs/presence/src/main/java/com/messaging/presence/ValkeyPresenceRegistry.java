package com.messaging.presence;

import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.RedisOperations;
import org.springframework.data.redis.core.SessionCallback;
import org.springframework.data.redis.core.StringRedisTemplate;

/**
 * Sorted set {@code presence:<userId>}; member {@code deviceId|gatewayId|connId}; score = lease expiry in
 * epoch milliseconds. Reads only return members whose score is in the future; writes also trim expired
 * members. The key itself expires after twice the TTL as a safety net for users who never reconnect.
 */
public class ValkeyPresenceRegistry implements PresenceRegistry {

    private static final String KEY_PREFIX = "presence:";

    private final StringRedisTemplate redis;
    private final Clock clock;
    private final Duration ttl;
    private final Duration keyTtl;

    public ValkeyPresenceRegistry(StringRedisTemplate redis, Clock clock, Duration ttl) {
        this.redis = redis;
        this.clock = clock;
        this.ttl = ttl;
        this.keyTtl = ttl.multipliedBy(2);
    }

    static String key(UUID userId) {
        return KEY_PREFIX + userId;
    }

    @Override
    public void register(UUID userId, PresenceEntry entry) {
        long now = clock.millis();
        redis.executePipelined(new SessionCallback<Object>() {
            @Override
            @SuppressWarnings("unchecked")
            public <K, V> Object execute(RedisOperations<K, V> operations) throws DataAccessException {
                renew((RedisOperations<String, String>) operations, userId, entry.member(), now);
                return null;
            }
        });
    }

    @Override
    public void heartbeat(String gatewayId, Collection<LocalConnection> connections) {
        if (connections.isEmpty()) {
            return;
        }
        long now = clock.millis();
        redis.executePipelined(new SessionCallback<Object>() {
            @Override
            @SuppressWarnings("unchecked")
            public <K, V> Object execute(RedisOperations<K, V> operations) throws DataAccessException {
                RedisOperations<String, String> ops = (RedisOperations<String, String>) operations;
                for (LocalConnection c : connections) {
                    PresenceEntry entry = new PresenceEntry(c.deviceId(), gatewayId, c.connId());
                    renew(ops, c.userId(), entry.member(), now);
                }
                return null;
            }
        });
    }

    @Override
    public void deregister(UUID userId, PresenceEntry entry) {
        redis.opsForZSet().remove(key(userId), entry.member());
    }

    @Override
    public List<PresenceEntry> lookup(UUID userId) {
        Set<String> members = redis.opsForZSet().rangeByScore(key(userId), clock.millis(), Double.POSITIVE_INFINITY);
        return parse(members);
    }

    @Override
    public Map<UUID, List<PresenceEntry>> lookupAll(Collection<UUID> userIds) {
        List<UUID> ordered = new ArrayList<>(new LinkedHashSet<>(userIds));
        Map<UUID, List<PresenceEntry>> result = new LinkedHashMap<>();
        if (ordered.isEmpty()) {
            return result;
        }
        long now = clock.millis();
        List<Object> replies = redis.executePipelined(new SessionCallback<Object>() {
            @Override
            @SuppressWarnings("unchecked")
            public <K, V> Object execute(RedisOperations<K, V> operations) throws DataAccessException {
                RedisOperations<String, String> ops = (RedisOperations<String, String>) operations;
                for (UUID userId : ordered) {
                    ops.opsForZSet().rangeByScore(key(userId), now, Double.POSITIVE_INFINITY);
                }
                return null;
            }
        });
        for (int i = 0; i < ordered.size(); i++) {
            Object reply = i < replies.size() ? replies.get(i) : null;
            result.put(ordered.get(i), reply instanceof Collection<?> members ? parse(members) : List.of());
        }
        return result;
    }

    private void renew(RedisOperations<String, String> ops, UUID userId, String member, long now) {
        String key = key(userId);
        ops.opsForZSet().add(key, member, now + ttl.toMillis());
        ops.opsForZSet().removeRangeByScore(key, Double.NEGATIVE_INFINITY, now);
        ops.expire(key, keyTtl);
    }

    private static List<PresenceEntry> parse(Collection<?> members) {
        if (members == null || members.isEmpty()) {
            return List.of();
        }
        List<PresenceEntry> entries = new ArrayList<>(members.size());
        for (Object member : members) {
            PresenceEntry entry = member == null ? null : PresenceEntry.parse(member.toString());
            if (entry != null) {
                entries.add(entry);
            }
        }
        return entries;
    }
}

package com.messaging.auth.ticket;

import com.messaging.auth.config.AuthProperties;
import com.messaging.common.security.CurrentUser;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

/**
 * One-time WebSocket tickets (D35). Stored as {@code ws:ticket:{ticket}} =
 * {@code userId|sessionId|deviceId} with a short TTL; ws-gateway consumes it with {@code GETDEL}.
 */
@Service
public class WsTicketService {

    public static final String KEY_PREFIX = "ws:ticket:";

    private final StringRedisTemplate redis;
    private final Duration ttl;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    public WsTicketService(StringRedisTemplate redis, AuthProperties properties, Clock clock) {
        this.redis = redis;
        this.ttl = properties.wsTicketTtl();
        this.clock = clock;
    }

    public WsTicket issue(CurrentUser user) {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String ticket = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        String value = user.userId() + "|" + user.sessionId() + "|" + user.deviceId();
        redis.opsForValue().set(KEY_PREFIX + ticket, value, ttl);
        return new WsTicket(ticket, clock.instant().plus(ttl));
    }

    public record WsTicket(String ticket, Instant expiresAt) {
    }
}

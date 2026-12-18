package com.messaging.gateway.handshake;

import com.messaging.gateway.revocation.DenylistReader;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.server.HandshakeInterceptor;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * Authenticates the upgrade request with the one-time ticket in {@code ?ticket=} (D35, D48). The ticket is
 * consumed with {@code GETDEL}, so it works once; a missing, expired, reused or revoked ticket gets 401 and
 * no socket is opened. Valkey being down gets 503.
 */
@Component
public class TicketHandshakeInterceptor implements HandshakeInterceptor {

    private static final Logger log = LoggerFactory.getLogger(TicketHandshakeInterceptor.class);
    private static final String KEY_PREFIX = "ws:ticket:";
    private static final String PARAM = "ticket";
    private static final int MAX_TICKET_LENGTH = 128;

    private final StringRedisTemplate redis;
    private final DenylistReader denylist;

    TicketHandshakeInterceptor(StringRedisTemplate redis, DenylistReader denylist) {
        this.redis = redis;
        this.denylist = denylist;
    }

    @Override
    public boolean beforeHandshake(ServerHttpRequest request, ServerHttpResponse response,
                                   WebSocketHandler wsHandler, Map<String, Object> attributes) {
        String ticket = UriComponentsBuilder.fromUri(request.getURI()).build().getQueryParams().getFirst(PARAM);
        if (ticket == null || ticket.isBlank() || ticket.length() > MAX_TICKET_LENGTH) {
            return reject(response, HttpStatus.UNAUTHORIZED);
        }
        String value;
        try {
            value = redis.opsForValue().getAndDelete(KEY_PREFIX + ticket);
        } catch (RuntimeException e) {
            log.warn("WS ticket lookup failed: {}", e.getMessage());
            return reject(response, HttpStatus.SERVICE_UNAVAILABLE);
        }
        ClientIdentity identity = value == null ? null : parse(value);
        if (identity == null || denylist.isDenied(identity.sessionId())) {
            return reject(response, HttpStatus.UNAUTHORIZED);
        }
        attributes.put(ClientIdentity.ATTRIBUTE, identity);
        return true;
    }

    @Override
    public void afterHandshake(ServerHttpRequest request, ServerHttpResponse response, WebSocketHandler wsHandler,
                               Exception exception) {
    }

    /** Ticket value written by processing-service: {@code userId|sessionId|deviceId}. */
    private static ClientIdentity parse(String value) {
        String[] parts = value.split("\\|", -1);
        if (parts.length != 3 || parts[2].isEmpty()) {
            log.warn("Malformed WS ticket value");
            return null;
        }
        try {
            return new ClientIdentity(UUID.fromString(parts[0]), UUID.fromString(parts[1]), parts[2]);
        } catch (IllegalArgumentException e) {
            log.warn("Malformed WS ticket value");
            return null;
        }
    }

    private static boolean reject(ServerHttpResponse response, HttpStatus status) {
        response.setStatusCode(status);
        return false;
    }
}

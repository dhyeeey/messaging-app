package com.messaging.auth.session;

import com.messaging.auth.config.AuthProperties;
import com.messaging.auth.outbox.OutboxWriter;
import com.messaging.auth.token.RefreshTokens;
import com.messaging.common.core.id.IdGenerator;
import com.messaging.common.kafka.Topics;
import com.messaging.common.kafka.event.SessionRevokedEvent;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Device sessions and refresh-token rotation. A refresh token is rotated on every use; the previous one
 * stays valid for a short grace window so concurrent refreshes (several tabs) are not mistaken for theft.
 * Presenting the previous token after the window revokes the session.
 */
@Service
public class SessionService {

    private final DeviceSessionRepository sessions;
    private final RefreshTokens refreshTokens;
    private final OutboxWriter outbox;
    private final ApplicationEventPublisher events;
    private final IdGenerator ids;
    private final Clock clock;
    private final AuthProperties properties;

    public SessionService(DeviceSessionRepository sessions, RefreshTokens refreshTokens, OutboxWriter outbox,
                          ApplicationEventPublisher events, IdGenerator ids, Clock clock,
                          AuthProperties properties) {
        this.sessions = sessions;
        this.refreshTokens = refreshTokens;
        this.outbox = outbox;
        this.events = events;
        this.ids = ids;
        this.clock = clock;
        this.properties = properties;
    }

    public record OpenedSession(DeviceSession session, String refreshToken) {
    }

    public sealed interface RefreshOutcome {
        /** Token was current: a new refresh token was issued and must be sent to the client. */
        record Rotated(DeviceSession session, String refreshToken) implements RefreshOutcome {
        }

        /** Token was the previous one, within the grace window: only a new access token is issued. */
        record Grace(DeviceSession session) implements RefreshOutcome {
        }

        record Rejected() implements RefreshOutcome {
        }
    }

    /**
     * Opens a session for a device. A previous session of the same device is replaced, and the oldest
     * sessions are revoked when the user is at the device limit.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public OpenedSession open(UUID userId, DeviceInfo device) {
        Instant now = clock.instant();
        List<DeviceSession> active = new ArrayList<>(sessions.findActiveByUserId(userId, now));

        List<DeviceSession> replaced = active.stream()
                .filter(s -> s.getDeviceId().equals(device.deviceId()))
                .toList();
        revoke(userId, replaced, RevocationReason.DEVICE_REPLACED);
        active.removeAll(replaced);

        int overflow = active.size() - (properties.maxDevices() - 1);
        if (overflow > 0) {
            List<DeviceSession> oldest = active.stream()
                    .sorted(Comparator.comparing(DeviceSession::getLastUsedAt))
                    .limit(overflow)
                    .toList();
            revoke(userId, oldest, RevocationReason.DEVICE_LIMIT);
        }

        String refreshToken = refreshTokens.generate();
        DeviceSession session = new DeviceSession(ids.newId(), userId, device.deviceId(), device.name(),
                device.platform() == null ? DevicePlatform.WEB : device.platform(),
                refreshTokens.hash(refreshToken), now, now.plus(properties.refreshTokenTtl()));
        sessions.save(session);
        return new OpenedSession(session, refreshToken);
    }

    @Transactional
    public RefreshOutcome refresh(String refreshToken) {
        if (refreshToken == null) {
            return new RefreshOutcome.Rejected();
        }
        String hash = refreshTokens.hash(refreshToken);
        DeviceSession session = sessions.findForRefresh(hash).orElse(null);
        Instant now = clock.instant();
        if (session == null || !session.isActive(now)) {
            return new RefreshOutcome.Rejected();
        }
        if (hash.equals(session.getRefreshTokenHash())) {
            String next = refreshTokens.generate();
            session.rotate(refreshTokens.hash(next), now, now.plus(properties.refreshGrace()),
                    now.plus(properties.refreshTokenTtl()));
            return new RefreshOutcome.Rotated(session, next);
        }
        if (session.getPrevValidUntil() != null && now.isBefore(session.getPrevValidUntil())) {
            return new RefreshOutcome.Grace(session);
        }
        revoke(session.getUserId(), List.of(session), RevocationReason.REFRESH_TOKEN_REUSE);
        return new RefreshOutcome.Rejected();
    }

    /** Revokes the session identified by the refresh cookie, or else by the access token's session id. */
    @Transactional
    public void logout(String refreshToken, UUID sessionIdFromToken) {
        DeviceSession session = null;
        if (refreshToken != null) {
            session = sessions.findForRefresh(refreshTokens.hash(refreshToken)).orElse(null);
        }
        if (session == null && sessionIdFromToken != null) {
            session = sessions.findById(sessionIdFromToken).orElse(null);
        }
        if (session != null && session.getRevokedAt() == null) {
            revoke(session.getUserId(), List.of(session), RevocationReason.LOGOUT);
        }
    }

    /** @return false if the session does not exist or belongs to someone else */
    @Transactional
    public boolean revokeOne(UUID userId, UUID sessionId) {
        DeviceSession session = sessions.findById(sessionId).orElse(null);
        if (session == null || !session.getUserId().equals(userId)) {
            return false;
        }
        if (session.getRevokedAt() == null) {
            revoke(userId, List.of(session), RevocationReason.SESSION_REVOKED);
        }
        return true;
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public void revokeAll(UUID userId, RevocationReason reason) {
        revoke(userId, sessions.findByUserIdAndRevokedAtIsNull(userId), reason);
    }

    @Transactional(readOnly = true)
    public List<DeviceSession> listActive(UUID userId) {
        return sessions.findActiveByUserId(userId, clock.instant());
    }

    private void revoke(UUID userId, List<DeviceSession> toRevoke, RevocationReason reason) {
        if (toRevoke.isEmpty()) {
            return;
        }
        Instant now = clock.instant();
        toRevoke.forEach(s -> s.revoke(now));
        List<UUID> sessionIds = toRevoke.stream().map(DeviceSession::getId).toList();
        UUID eventId = outbox.newEventId();
        outbox.append(eventId, userId, SessionRevokedEvent.TYPE, Topics.AUTH_SESSION_REVOKED, userId.toString(),
                new SessionRevokedEvent(eventId, userId, sessionIds, reason.name(), now));
        events.publishEvent(new SessionsRevoked(sessionIds));
    }
}

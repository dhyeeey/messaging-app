package com.messaging.auth.session;

import com.messaging.auth.config.AuthProperties;
import com.messaging.common.security.SessionDenylist;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Denies revoked sessions for one access-token lifetime, after the revocation committed. If Valkey is
 * down the revocation still holds for refresh; already-issued access tokens then live until expiry.
 */
@Component
class SessionDenylistUpdater {

    private static final Logger log = LoggerFactory.getLogger(SessionDenylistUpdater.class);

    private final SessionDenylist denylist;
    private final Duration ttl;

    SessionDenylistUpdater(SessionDenylist denylist, AuthProperties properties) {
        this.denylist = denylist;
        this.ttl = properties.accessTokenTtl();
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void onRevoked(SessionsRevoked event) {
        for (var sessionId : event.sessionIds()) {
            try {
                denylist.deny(sessionId, ttl);
            } catch (RuntimeException e) {
                log.warn("Could not add session {} to the denylist: {}", sessionId, e.getMessage());
            }
        }
    }
}

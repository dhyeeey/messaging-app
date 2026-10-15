package com.messaging.common.security;

import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * Rejects tokens whose session was logged out. If Valkey is unreachable the token is accepted (fail-open):
 * access tokens expire within minutes and an outage of the denylist must not log everyone out.
 */
public class SessionNotDeniedValidator implements OAuth2TokenValidator<Jwt> {

    private static final Logger log = LoggerFactory.getLogger(SessionNotDeniedValidator.class);
    private static final OAuth2Error MISSING_SID =
            new OAuth2Error(OAuth2ErrorCodes.INVALID_TOKEN, "Token has no session id", null);
    private static final OAuth2Error REVOKED =
            new OAuth2Error(OAuth2ErrorCodes.INVALID_TOKEN, "Session has been revoked", null);

    private final SessionDenylist denylist;

    public SessionNotDeniedValidator(SessionDenylist denylist) {
        this.denylist = denylist;
    }

    @Override
    public OAuth2TokenValidatorResult validate(Jwt token) {
        String sid = token.getClaimAsString(TokenClaims.SESSION_ID);
        if (sid == null) {
            return OAuth2TokenValidatorResult.failure(MISSING_SID);
        }
        UUID sessionId;
        try {
            sessionId = UUID.fromString(sid);
        } catch (IllegalArgumentException e) {
            return OAuth2TokenValidatorResult.failure(MISSING_SID);
        }
        try {
            if (denylist.isDenied(sessionId)) {
                return OAuth2TokenValidatorResult.failure(REVOKED);
            }
        } catch (RuntimeException e) {
            log.warn("Session denylist unavailable, accepting token: {}", e.getMessage());
        }
        return OAuth2TokenValidatorResult.success();
    }
}

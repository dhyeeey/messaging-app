package com.messaging.common.security;

import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtValidators;

/** The validation every service applies to access tokens: expiry, issuer, and session not logged out. */
public final class MessagingJwtValidators {

    private MessagingJwtValidators() {
    }

    public static OAuth2TokenValidator<Jwt> create(String issuer, SessionDenylist denylist) {
        return new DelegatingOAuth2TokenValidator<>(
                JwtValidators.createDefaultWithIssuer(issuer),
                new SessionNotDeniedValidator(denylist));
    }
}

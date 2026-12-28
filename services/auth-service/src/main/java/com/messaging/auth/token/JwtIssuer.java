package com.messaging.auth.token;

import com.messaging.auth.config.AuthProperties;
import com.messaging.common.core.id.IdGenerator;
import com.messaging.common.security.TokenClaims;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.nimbusds.jose.jwk.JWKSet;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.stereotype.Component;

/** Issues short-lived access tokens: {@code sub}=user, {@code sid}=device session, {@code did}=device. */
@Component
public class JwtIssuer {

    private static final String SCOPE = "user";

    private final JwtEncoder encoder;
    private final String keyId;
    private final String issuer;
    private final Duration ttl;
    private final IdGenerator ids;
    private final Clock clock;

    public JwtIssuer(SigningKeyProvider keys, AuthProperties properties, IdGenerator ids, Clock clock) {
        this.encoder = new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(keys.signingKey())));
        this.keyId = keys.signingKey().getKeyID();
        this.issuer = properties.issuer();
        this.ttl = properties.accessTokenTtl();
        this.ids = ids;
        this.clock = clock;
    }

    public AccessToken issue(UUID userId, UUID sessionId, UUID deviceId) {
        Instant now = clock.instant();
        Instant expiresAt = now.plus(ttl);
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(issuer)
                .subject(userId.toString())
                .id(ids.newId().toString())
                .issuedAt(now)
                .expiresAt(expiresAt)
                .claim(TokenClaims.SESSION_ID, sessionId.toString())
                .claim(TokenClaims.DEVICE_ID, deviceId.toString())
                .claim(TokenClaims.SCOPE, SCOPE)
                .build();
        JwsHeader header = JwsHeader.with(SignatureAlgorithm.ES256).keyId(keyId).build();
        String token = encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
        return new AccessToken(token, expiresAt);
    }

    public Duration ttl() {
        return ttl;
    }
}

package com.messaging.auth.config;

import com.messaging.auth.token.SigningKeyProvider;
import com.messaging.common.security.MessagingJwtValidators;
import com.messaging.common.security.SessionDenylist;
import com.messaging.common.security.StatelessJwtSecurity;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.nimbusds.jose.proc.JWSVerificationKeySelector;
import com.nimbusds.jose.proc.SecurityContext;
import com.nimbusds.jwt.proc.DefaultJWTProcessor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.web.SecurityFilterChain;

@Configuration(proxyBeanMethods = false)
class SecurityConfig {

    private static final String[] PUBLIC_PATHS = {
            "/auth/register",
            "/auth/register/username",
            "/auth/register/verifications",
            "/auth/register/verifications/*/confirm",
            "/auth/login",
            "/auth/refresh",
            "/auth/logout",
            "/auth/password/forgot",
            "/auth/password/reset",
            "/.well-known/jwks.json",
    };

    @Bean
    @ConditionalOnWebApplication
    SecurityFilterChain securityFilterChain(HttpSecurity http, StatelessJwtSecurity security) throws Exception {
        return security.build(http, PUBLIC_PATHS);
    }

    /** processing-service verifies its own tokens with its in-memory public key instead of calling its JWKS URL. */
    @Bean
    JwtDecoder jwtDecoder(SigningKeyProvider keys, AuthProperties properties, SessionDenylist denylist) {
        DefaultJWTProcessor<SecurityContext> processor = new DefaultJWTProcessor<>();
        processor.setJWSKeySelector(
                new JWSVerificationKeySelector<>(JWSAlgorithm.ES256, new ImmutableJWKSet<>(keys.publicJwkSet())));
        // Claims are validated by Spring Security's validators below, not by Nimbus.
        processor.setJWTClaimsSetVerifier((claims, context) -> { });
        NimbusJwtDecoder decoder = new NimbusJwtDecoder(processor);
        decoder.setJwtValidator(MessagingJwtValidators.create(properties.issuer(), denylist));
        return decoder;
    }
}

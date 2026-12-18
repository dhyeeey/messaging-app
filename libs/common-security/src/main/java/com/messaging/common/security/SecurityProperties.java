package com.messaging.common.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param issuer  expected {@code iss} of access tokens
 * @param jwksUri JWK Set of processing-service; when set, a JWKS-backed {@code JwtDecoder} is auto-configured.
 *                processing-service leaves it empty and verifies with its own key.
 */
@ConfigurationProperties("messaging.security")
public record SecurityProperties(String issuer, String jwksUri) {
}

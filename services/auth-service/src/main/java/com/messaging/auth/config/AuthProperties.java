package com.messaging.auth.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("messaging.auth")
public record AuthProperties(
        String issuer,
        Duration accessTokenTtl,
        Duration refreshTokenTtl,
        Duration refreshGrace,
        int maxDevices,
        Duration wsTicketTtl,
        String defaultPhoneRegion,
        int passwordHashingThreads,
        Jwt jwt,
        Otp otp,
        Cookie cookie,
        Email email,
        Sms sms) {

    /**
     * @param delivery {@code log} writes messages to the log (local development only), {@code smtp} sends them
     *                 through the SMTP server configured under {@code spring.mail}
     * @param from     sender address, e.g. {@code Messaging <no-reply@example.com>}
     */
    public record Email(String delivery, String from) {
    }

    /**
     * @param delivery {@code disabled} (no SMS provider: phone verification is rejected), {@code mailpit}
     *                 (SMS delivered as email through {@code spring.mail}, local development only) or {@code log}
     *                 (local development only)
     */
    public record Sms(String delivery) {

        public boolean enabled() {
            return !"disabled".equalsIgnoreCase(delivery);
        }
    }

    /**
     * PEM files of the ES256 (P-256) signing key pair. When both are empty an ephemeral key is generated at
     * startup (local development only: tokens become invalid on restart).
     */
    public record Jwt(String privateKeyPath, String publicKeyPath) {
    }

    /**
     * @param hmacSecret key for hashing codes at rest; when empty a random key is generated at startup
     *                   (local development only: pending codes become invalid on restart)
     */
    public record Otp(String hmacSecret, Duration ttl, int maxAttempts) {
    }

    public record Cookie(String name, String path, boolean secure) {
    }
}

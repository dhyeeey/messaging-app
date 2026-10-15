package com.messaging.auth.otp;

import com.messaging.auth.config.AuthProperties;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * HMAC-SHA256 of {@code challengeId:code}. A 6-digit code has only a million values, so a plain hash would
 * be reversed instantly from a database dump; the server-side key prevents that.
 */
@Component
public class OtpCodeHasher {

    private static final Logger log = LoggerFactory.getLogger(OtpCodeHasher.class);
    private static final String ALGORITHM = "HmacSHA256";

    private final SecretKeySpec key;

    public OtpCodeHasher(AuthProperties properties) {
        String secret = properties.otp().hmacSecret();
        byte[] keyBytes;
        if (secret == null || secret.isBlank()) {
            log.warn("OTP_HMAC_SECRET is not set; using a random key. Pending codes are lost on restart. "
                    + "Set it outside local development.");
            keyBytes = new byte[32];
            new SecureRandom().nextBytes(keyBytes);
        } else {
            keyBytes = secret.getBytes(StandardCharsets.UTF_8);
        }
        this.key = new SecretKeySpec(keyBytes, ALGORITHM);
    }

    public String hash(UUID challengeId, String code) {
        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(key);
            byte[] digest = mac.doFinal((challengeId + ":" + code).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HMAC-SHA256 unavailable", e);
        }
    }

    public boolean matches(UUID challengeId, String code, String expectedHash) {
        byte[] actual = hash(challengeId, code).getBytes(StandardCharsets.US_ASCII);
        byte[] expected = expectedHash.getBytes(StandardCharsets.US_ASCII);
        return MessageDigest.isEqual(actual, expected);
    }
}

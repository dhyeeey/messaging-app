package com.messaging.auth.otp;

import static org.junit.jupiter.api.Assertions.*;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class OtpChallengeTest {

    private static final Instant NOW = Instant.EPOCH;
    private static final Duration TTL = Duration.ofMinutes(30);

    private final OtpChallenge proof = new OtpChallenge(UUID.randomUUID(), OtpChannel.EMAIL, "test@example.test",
            OtpPurpose.REGISTER_EMAIL, null, "hash", NOW, NOW.plusSeconds(600));

    @Test
    void registrationRequiresConfirmationAndCanOnlyRedeemOnce() {
        assertFalse(proof.isRedeemable(NOW, TTL));
        proof.consume(NOW);
        assertTrue(proof.isRedeemable(NOW, TTL));
        proof.redeem(NOW);
        assertFalse(proof.isRedeemable(NOW, TTL));
    }

    @Test
    void registrationProofExpiresRelativeToConfirmation() {
        Instant confirmed = NOW.plusSeconds(30);
        proof.consume(confirmed);
        assertTrue(proof.isRedeemable(confirmed.plus(TTL).minusSeconds(1), TTL));
        assertFalse(proof.isRedeemable(confirmed.plus(TTL), TTL));
    }
}

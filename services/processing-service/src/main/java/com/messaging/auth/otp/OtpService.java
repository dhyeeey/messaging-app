package com.messaging.auth.otp;

import com.messaging.auth.config.AuthProperties;
import com.messaging.common.core.id.IdGenerator;
import com.messaging.common.web.error.ApiException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

@Service
public class OtpService {

    private final OtpChallengeRepository challenges;
    private final OtpCodeHasher hasher;
    private final IdGenerator ids;
    private final Clock clock;
    private final AuthProperties.Otp config;
    private final SecureRandom random = new SecureRandom();

    public OtpService(OtpChallengeRepository challenges, OtpCodeHasher hasher, IdGenerator ids, Clock clock,
                      AuthProperties properties) {
        this.challenges = challenges;
        this.hasher = hasher;
        this.ids = ids;
        this.clock = clock;
        this.config = properties.otp();
    }

    /**
     * Stores a new challenge. The caller sends the returned code after this commits (or deliberately
     * does not send it, e.g. when the target already has an account).
     */
    public IssuedOtp issue(OtpChannel channel, String target, OtpPurpose purpose, UUID userId) {
        Instant now = clock.instant();
        UUID id = ids.newId();
        String code = "%06d".formatted(random.nextInt(1_000_000));
        OtpChallenge challenge = new OtpChallenge(id, channel, target, purpose, userId,
                hasher.hash(id, code), now, now.plus(config.ttl()));
        return new IssuedOtp(challenges.save(challenge), code);
    }

    /**
     * Checks a code against a challenge loaded with {@link OtpChallengeRepository#findForUpdate}. Must run
     * in the caller's transaction: a wrong code increments the attempt counter, a correct one consumes the
     * challenge. Callers must commit even when this returns false so the attempt is counted.
     */
    public boolean verify(OtpChallenge challenge, OtpPurpose expectedPurpose, String code) {
        Instant now = clock.instant();
        if (challenge == null || challenge.getPurpose() != expectedPurpose) {
            return false;
        }
        if (!now.isBefore(challenge.getExpiresAt())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "CODE_EXPIRED",
                    "Code expired. Request a new code to continue.");
        }
        if (!challenge.isUsable(now, config.maxAttempts())) {
            return false;
        }
        if (code == null || !hasher.matches(challenge.getId(), code, challenge.getCodeHash())) {
            challenge.recordFailedAttempt();
            return false;
        }
        challenge.consume(now);
        return true;
    }

    public static ApiException invalidCode() {
        return new ApiException(HttpStatus.BAD_REQUEST, "INVALID_CODE", "The code is invalid or has expired.");
    }
}

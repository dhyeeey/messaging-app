package com.messaging.auth.otp;

import com.messaging.auth.persistence.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * A one-time code sent by email or SMS. Only an HMAC of the code is stored.
 */
@Entity
@Table(schema = "identity", name = "otp_challenges")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class OtpChallenge extends BaseEntity<UUID> {

    @Id
    private UUID id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 8, updatable = false)
    private OtpChannel channel;

    /** Normalized email or E.164 phone the code was sent to. */
    @Column(nullable = false, length = 320, updatable = false)
    private String target;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32, updatable = false)
    private OtpPurpose purpose;

    /** Null only for REGISTER_EMAIL and REGISTER_PHONE. */
    @Column(name = "user_id", updatable = false)
    private UUID userId;

    @Column(name = "code_hash", nullable = false, length = 128, updatable = false)
    private String codeHash;

    @Column(nullable = false)
    private int attempts;

    @Column(name = "expires_at", nullable = false, updatable = false)
    private Instant expiresAt;

    @Column(name = "consumed_at")
    private Instant consumedAt;

    /** Set when sign-up uses this confirmed REGISTER_* challenge as proof; a proof works only once. */
    @Column(name = "redeemed_at")
    private Instant redeemedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public OtpChallenge(UUID id, OtpChannel channel, String target, OtpPurpose purpose, UUID userId,
                        String codeHash, Instant now, Instant expiresAt) {
        this.id = id;
        this.channel = channel;
        this.target = target;
        this.purpose = purpose;
        this.userId = userId;
        this.codeHash = codeHash;
        this.attempts = 0;
        this.createdAt = now;
        this.expiresAt = expiresAt;
    }

    public boolean isUsable(Instant now, int maxAttempts) {
        return consumedAt == null && now.isBefore(expiresAt) && attempts < maxAttempts;
    }

    public void recordFailedAttempt() {
        this.attempts++;
    }

    public void consume(Instant now) {
        this.consumedAt = now;
    }

    /** A confirmed sign-up challenge that has not been used yet and was confirmed less than {@code ttl} ago. */
    public boolean isRedeemable(Instant now, Duration ttl) {
        return purpose.isRegistration() && consumedAt != null && redeemedAt == null
                && now.isBefore(consumedAt.plus(ttl));
    }

    public void redeem(Instant now) {
        this.redeemedAt = now;
    }
}

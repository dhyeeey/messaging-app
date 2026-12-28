package com.messaging.auth.session;

import com.messaging.auth.persistence.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * A logged-in device. {@code id} is the {@code sid} claim of access tokens. Refresh tokens rotate on every
 * use; the previous hash stays valid for a short grace window so a retried refresh does not log the user
 * out. Presenting any older token of the same family revokes the family.
 */
@Entity
@Table(schema = "identity", name = "device_sessions")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class DeviceSession extends BaseEntity<UUID> {

    @Id
    private UUID id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(name = "device_id", nullable = false, updatable = false)
    private UUID deviceId;

    @Column(name = "device_name", length = 128)
    private String deviceName;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16, updatable = false)
    private DevicePlatform platform;

    /** SHA-256 hex of the current refresh token. */
    @Column(name = "refresh_token_hash", nullable = false, length = 64)
    private String refreshTokenHash;

    @Column(name = "family_id", nullable = false, updatable = false)
    private UUID familyId;

    @Column(name = "prev_refresh_token_hash", length = 64)
    private String prevRefreshTokenHash;

    @Column(name = "prev_valid_until")
    private Instant prevValidUntil;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "last_used_at", nullable = false)
    private Instant lastUsedAt;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    public DeviceSession(UUID id, UUID userId, UUID deviceId, String deviceName, DevicePlatform platform,
                         String refreshTokenHash, Instant now, Instant expiresAt) {
        this.id = id;
        this.userId = userId;
        this.deviceId = deviceId;
        this.deviceName = deviceName;
        this.platform = platform;
        this.refreshTokenHash = refreshTokenHash;
        this.familyId = id;
        this.createdAt = now;
        this.lastUsedAt = now;
        this.expiresAt = expiresAt;
    }

    public boolean isActive(Instant now) {
        return revokedAt == null && now.isBefore(expiresAt);
    }

    public void rotate(String newRefreshTokenHash, Instant now, Instant graceUntil, Instant newExpiresAt) {
        this.prevRefreshTokenHash = this.refreshTokenHash;
        this.prevValidUntil = graceUntil;
        this.refreshTokenHash = newRefreshTokenHash;
        this.lastUsedAt = now;
        this.expiresAt = newExpiresAt;
    }

    public void revoke(Instant now) {
        if (revokedAt == null) {
            this.revokedAt = now;
        }
    }
}

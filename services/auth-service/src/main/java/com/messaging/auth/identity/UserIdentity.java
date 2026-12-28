package com.messaging.auth.identity;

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
 * A verified email or phone (E.164) belonging to a user. Values are stored normalized to lowercase.
 */
@Entity
@Table(schema = "identity", name = "user_identities")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class UserIdentity extends BaseEntity<UUID> {

    @Id
    private UUID id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16, updatable = false)
    private IdentityType type;

    @Column(name = "value_normalized", nullable = false, length = 320, updatable = false)
    private String valueNormalized;

    @Column(name = "verified_at", nullable = false)
    private Instant verifiedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public UserIdentity(UUID id, UUID userId, IdentityType type, String valueNormalized, Instant now) {
        this.id = id;
        this.userId = userId;
        this.type = type;
        this.valueNormalized = valueNormalized;
        this.verifiedAt = now;
        this.createdAt = now;
    }
}

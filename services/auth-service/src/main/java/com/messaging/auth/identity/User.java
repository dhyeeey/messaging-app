package com.messaging.auth.identity;

import com.messaging.auth.persistence.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(schema = "identity", name = "users")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class User extends BaseEntity<UUID> {

    @Id
    private UUID id;

    /** Lowercase handle (D42), chosen at sign-up. */
    @Column(nullable = false, length = 32)
    @Setter
    private String username;

    @Setter
    @Column(name = "display_name", nullable = false, length = 64)
    private String displayName;

    @Setter
    @Column(name = "avatar_url", length = 512)
    private String avatarUrl;

    @Setter
    @Column(name = "password_hash", nullable = false)
    private String passwordHash;

    @Setter
    @Column(nullable = false)
    private boolean active;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Setter
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public User(UUID id, String username, String displayName, String passwordHash, Instant now) {
        this.id = id;
        this.username = username;
        this.displayName = displayName;
        this.passwordHash = passwordHash;
        this.active = true;
        this.createdAt = now;
        this.updatedAt = now;
    }
}

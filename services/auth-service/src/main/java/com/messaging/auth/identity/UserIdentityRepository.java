package com.messaging.auth.identity;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserIdentityRepository extends JpaRepository<UserIdentity, UUID> {

    /** {@code valueNormalized} must already be normalized (lowercase email, E.164 phone). */
    Optional<UserIdentity> findByTypeAndValueNormalized(IdentityType type, String valueNormalized);

    boolean existsByTypeAndValueNormalized(IdentityType type, String valueNormalized);

    List<UserIdentity> findByUserId(UUID userId);
}

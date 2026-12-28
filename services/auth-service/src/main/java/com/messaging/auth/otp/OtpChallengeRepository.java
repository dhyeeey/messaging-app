package com.messaging.auth.otp;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OtpChallengeRepository extends JpaRepository<OtpChallenge, UUID> {

    /** Row-locked so concurrent guesses against one challenge are counted one by one. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from OtpChallenge c where c.id = :id")
    Optional<OtpChallenge> findForUpdate(@Param("id") UUID id);

    void deleteByUserIdAndPurpose(UUID userId, OtpPurpose purpose);

    @Modifying
    @Query(value = "DELETE FROM identity.otp_challenges WHERE expires_at < :before", nativeQuery = true)
    int deleteExpiredBefore(@Param("before") Instant before);
}

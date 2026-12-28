package com.messaging.auth.session;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DeviceSessionRepository extends JpaRepository<DeviceSession, UUID> {

    /** Row-locked so two concurrent refreshes of the same session serialize. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from DeviceSession s where s.refreshTokenHash = :hash or s.prevRefreshTokenHash = :hash")
    Optional<DeviceSession> findForRefresh(@Param("hash") String hash);

    @Query("""
            select s from DeviceSession s
            where s.userId = :userId and s.revokedAt is null and s.expiresAt > :now
            order by s.lastUsedAt desc
            """)
    List<DeviceSession> findActiveByUserId(@Param("userId") UUID userId, @Param("now") Instant now);

    List<DeviceSession> findByUserIdAndRevokedAtIsNull(UUID userId);
}

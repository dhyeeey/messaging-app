package com.messaging.auth.identity;

import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserRepository extends JpaRepository<User, UUID> {

    /** {@code username} must already be normalized to lowercase. */
    Optional<User> findByUsername(String username);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.id = :id")
    Optional<User> findForUpdate(@Param("id") UUID id);

    boolean existsByUsername(String username);

    long countByIdIn(Collection<UUID> ids);

    List<User> findByIdIn(Collection<UUID> ids);

    /**
     * Active users whose username or display name contains the query (served by the trigram indexes), best
     * matches first: exact username, username prefix, name prefix, a word of the name, anything else.
     * Patterns must be lowercase with {@code \ % _} escaped by {@code \}.
     */
    @Query("""
            select u from User u
            where u.active = true and u.id <> :excludeId
              and (u.username like :contains escape '\\' or lower(u.displayName) like :contains escape '\\')
            order by case
                       when u.username = :exact then 0
                       when u.username like :prefix escape '\\' then 1
                       when lower(u.displayName) like :prefix escape '\\' then 2
                       when lower(u.displayName) like :wordPrefix escape '\\' then 3
                       else 4
                     end,
                     lower(u.displayName), u.id
            """)
    List<User> search(@Param("exact") String exact,
                      @Param("prefix") String prefix,
                      @Param("wordPrefix") String wordPrefix,
                      @Param("contains") String contains,
                      @Param("excludeId") UUID excludeId,
                      Limit limit);
}

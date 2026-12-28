package com.soham.expencetracker.repository;

import com.soham.expencetracker.entity.PasswordResetTokenEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

public interface PasswordResetTokenRepository extends JpaRepository<PasswordResetTokenEntity, UUID> {

    Optional<PasswordResetTokenEntity> findByTokenHash(String tokenHash);

    long countByUserIdAndCreatedAtAfter(UUID userId, OffsetDateTime after);

    /** Returns 1 for exactly one caller, 0 if the token is already used or expired. */
    @Modifying
    @Query("""
            update PasswordResetTokenEntity t set t.usedAt = :now
            where t.id = :id and t.usedAt is null and t.expiresAt > :now""")
    int consume(@Param("id") UUID id, @Param("now") OffsetDateTime now);

    @Modifying
    @Query("""
            update PasswordResetTokenEntity t set t.usedAt = :now
            where t.userId = :userId and t.usedAt is null""")
    int invalidateAllForUser(@Param("userId") UUID userId, @Param("now") OffsetDateTime now);

    @Modifying
    @Query("""
            delete from PasswordResetTokenEntity t
            where t.createdAt < :cutoff and t.expiresAt < :now""")
    int deleteStale(@Param("cutoff") OffsetDateTime cutoff, @Param("now") OffsetDateTime now);
}

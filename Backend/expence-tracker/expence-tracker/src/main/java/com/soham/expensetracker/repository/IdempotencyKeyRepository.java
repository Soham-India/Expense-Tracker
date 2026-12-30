package com.soham.expensetracker.repository;

import com.soham.expensetracker.entity.IdempotencyKeyEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

public interface IdempotencyKeyRepository extends JpaRepository<IdempotencyKeyEntity, UUID> {

    Optional<IdempotencyKeyEntity> findByUserIdAndIdempotencyKey(UUID userId, String idempotencyKey);

    @Modifying
    @Query(value = """
            INSERT INTO idempotency_keys (id, user_id, idempotency_key, method, path, request_hash, response_status, response_body, created_at, expires_at)
            VALUES (:id, :userId, :key, :method, :path, :requestHash, 0, NULL, :now, :expiresAt)
            ON CONFLICT (user_id, idempotency_key) DO NOTHING
            """, nativeQuery = true)
    int insertPendingIfAbsent(@Param("id") UUID id,
                              @Param("userId") UUID userId,
                              @Param("key") String key,
                              @Param("method") String method,
                              @Param("path") String path,
                              @Param("requestHash") String requestHash,
                              @Param("now") OffsetDateTime now,
                              @Param("expiresAt") OffsetDateTime expiresAt);

    @Modifying
    @Query("""
            delete from IdempotencyKeyEntity k
            where k.userId = :userId and k.idempotencyKey = :key and k.expiresAt < :now
            """)
    int deleteExpiredForKey(@Param("userId") UUID userId,
                            @Param("key") String key,
                            @Param("now") OffsetDateTime now);

    @Modifying
    @Query("""
            update IdempotencyKeyEntity k
            set k.responseStatus = :status, k.responseBody = :body
            where k.userId = :userId and k.idempotencyKey = :key
            """)
    int markCompleted(@Param("userId") UUID userId,
                      @Param("key") String key,
                      @Param("status") int status,
                      @Param("body") String body);

    /** SKIP LOCKED: clean-up must never wait for, or block, a running request. */
    @Modifying
    @Query(value = """
            DELETE FROM idempotency_keys WHERE id IN (
                SELECT id FROM idempotency_keys WHERE expires_at < now()
                ORDER BY expires_at LIMIT :batch FOR UPDATE SKIP LOCKED)
            """, nativeQuery = true)
    int deleteExpiredBatch(@Param("batch") int batch);

    /** Bounds how long a duplicate request waits for the first one. */
    @Modifying
    @Query(value = "SET LOCAL lock_timeout = '5s'", nativeQuery = true)
    void limitLockWait();

    @Modifying
    @Query(value = "SET LOCAL lock_timeout TO DEFAULT", nativeQuery = true)
    void resetLockWait();
}

package com.soham.expensetracker.service;

import com.soham.expensetracker.entity.IdempotencyKeyEntity;
import com.soham.expensetracker.repository.IdempotencyKeyRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.HexFormat;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

/**
 * Runs a POST at most once per user and key (E5).
 *
 * <p>The key row and the business change share ONE transaction: either both
 * are committed or neither is. A crash or a failed key update can therefore
 * never leave a created record without its key (which would duplicate it on
 * retry), nor a pending key that blocks retries.
 *
 * <p>A second request with the same key waits on the unique index until the
 * first one finishes, then replays its response or, if it failed, runs.
 */
@Slf4j
@Service
public class IdempotencyService {

    private static final Duration KEY_TTL = Duration.ofHours(24);
    private static final Duration PURGE_INTERVAL = Duration.ofHours(1);
    private static final int PURGE_BATCH = 500;

    private final IdempotencyKeyRepository repository;
    private final TransactionTemplate transaction;
    private final AtomicLong nextPurgeNanos = new AtomicLong(System.nanoTime());

    public IdempotencyService(IdempotencyKeyRepository repository,
                              PlatformTransactionManager transactionManager) {
        this.repository = repository;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    /** The response produced by the guarded request. */
    public record Captured(int status, String body) {
        boolean successful() {
            return status >= 200 && status < 300;
        }
    }

    public Result executeOnce(UUID userId, String key, String method, String path, String requestHash,
                              Supplier<Captured> request) {
        return transaction.execute(tx -> {
            Result earlier = claim(userId, key, method, path, requestHash);
            if (earlier != null) {
                return earlier;
            }
            Captured response = request.get();
            if (!response.successful()) {
                tx.setRollbackOnly();
                return Result.executed();
            }
            // Surface constraint and version conflicts here, while they can still become a 409.
            repository.flush();
            repository.markCompleted(userId, key, response.status(), response.body());
            return Result.executed();
        });
    }

    /** Null when this request now owns the key. */
    private Result claim(UUID userId, String key, String method, String path, String requestHash) {
        OffsetDateTime now = OffsetDateTime.now();
        int inserted;
        try {
            repository.limitLockWait();
            repository.deleteExpiredForKey(userId, key, now);
            inserted = repository.insertPendingIfAbsent(
                    UUID.randomUUID(), userId, key, method, path, requestHash, now, now.plus(KEY_TTL));
        } catch (PessimisticLockingFailureException e) {
            throw new KeyInProgressException(e);
        }
        if (inserted > 0) {
            repository.resetLockWait();
            return null;
        }
        IdempotencyKeyEntity existing = repository.findByUserIdAndIdempotencyKey(userId, key).orElse(null);
        if (existing == null || existing.getResponseStatus() == 0) {
            return new Result(Status.IN_PROGRESS, 409, null);
        }
        if (!existing.getRequestHash().equals(requestHash)) {
            return new Result(Status.PAYLOAD_CONFLICT, 409, null);
        }
        return new Result(Status.REPLAY, existing.getResponseStatus(), existing.getResponseBody());
    }

    /**
     * Deletes expired keys at most once an hour, on the back of a real request
     * rather than a timer so an idle database can still scale to zero.
     */
    public void purgeExpired() {
        long due = nextPurgeNanos.get();
        long now = System.nanoTime();
        if (now - due < 0 || !nextPurgeNanos.compareAndSet(due, now + PURGE_INTERVAL.toNanos())) {
            return;
        }
        try {
            transaction.executeWithoutResult(tx -> repository.deleteExpiredBatch(PURGE_BATCH));
        } catch (RuntimeException e) {
            log.warn("Could not delete expired idempotency keys: {}", e.getClass().getSimpleName());
        }
    }

    public static String hashRequest(String method, String path, byte[] bodyBytes) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update(method.getBytes(StandardCharsets.UTF_8));
            digest.update((byte) '\n');
            digest.update(path.getBytes(StandardCharsets.UTF_8));
            digest.update((byte) '\n');
            if (bodyBytes != null) {
                digest.update(bodyBytes);
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    public enum Status {
        EXECUTED,
        REPLAY,
        PAYLOAD_CONFLICT,
        IN_PROGRESS
    }

    public record Result(Status status, int responseStatus, String responseBody) {
        static Result executed() {
            return new Result(Status.EXECUTED, 0, null);
        }
    }

    /** Another request holding the same key did not finish in time. */
    public static final class KeyInProgressException extends RuntimeException {
        KeyInProgressException(Throwable cause) {
            super(cause);
        }
    }
}

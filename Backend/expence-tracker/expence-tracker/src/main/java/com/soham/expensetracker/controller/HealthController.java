package com.soham.expensetracker.controller;

import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Health probes (E6).
 *
 * <p>{@code /api/health} and {@code /api/health/live} say the process is up and
 * never touch the database. Render polls its health check constantly, so a
 * database query there would keep Neon awake all month, and a database outage
 * would make Render restart a healthy process.
 *
 * <p>{@code /api/health/ready} checks PostgreSQL and is meant for an external
 * uptime monitor. It is public, so concurrent calls share a single check.
 */
@Slf4j
@RestController
@RequestMapping("/api/health")
public class HealthController {

    private static final Duration READY_LIMIT = Duration.ofSeconds(4);
    private static final int VALIDATION_SECONDS = 3;
    private static final Map<String, Object> LIVE = Map.of("status", "UP", "probe", "liveness");

    private final DataSource dataSource;
    private final Duration readyLimit;
    private final ExecutorService probeThread = Executors.newSingleThreadExecutor(
            Thread.ofPlatform().daemon().name("readiness-probe").factory());
    private CompletableFuture<Long> probe;

    @Autowired
    public HealthController(DataSource dataSource) {
        this(dataSource, READY_LIMIT);
    }

    HealthController(DataSource dataSource, Duration readyLimit) {
        this.dataSource = dataSource;
        this.readyLimit = readyLimit;
    }

    @GetMapping({"", "/live"})
    public Map<String, Object> live() {
        return LIVE;
    }

    @GetMapping("/ready")
    public ResponseEntity<Map<String, Object>> ready() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("probe", "readiness");
        try {
            // The pool alone may wait 30 seconds for a connection; probes give up long before.
            long latencyMs = currentProbe().get(readyLimit.toMillis(), TimeUnit.MILLISECONDS);
            body.put("status", "UP");
            body.put("database", "UP");
            body.put("latencyMs", latencyMs);
            return ResponseEntity.ok(body);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            log.error("Readiness check failed, database unavailable: {}", e.toString());
        }
        body.put("status", "DOWN");
        body.put("database", "DOWN");
        return ResponseEntity.status(503).body(body);
    }

    private synchronized CompletableFuture<Long> currentProbe() {
        if (probe == null || probe.isDone()) {
            probe = CompletableFuture.supplyAsync(this::pingDatabase, probeThread);
        }
        return probe;
    }

    private long pingDatabase() {
        long start = System.nanoTime();
        try (Connection connection = dataSource.getConnection()) {
            if (!connection.isValid(VALIDATION_SECONDS)) {
                throw new IllegalStateException("connection is not valid");
            }
        } catch (SQLException e) {
            throw new IllegalStateException(e.getClass().getSimpleName(), e);
        }
        return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
    }

    @PreDestroy
    void stop() {
        probeThread.shutdownNow();
    }
}

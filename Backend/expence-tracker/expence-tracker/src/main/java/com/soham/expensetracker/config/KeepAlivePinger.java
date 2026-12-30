package com.soham.expensetracker.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Keeps the Render free instance awake by pinging /api/health/live (so it does
 * not wake Neon Postgres unnecessarily), while tracking consecutive failures
 * for alert visibility.
 */
@Slf4j
@Configuration
@EnableScheduling
@ConditionalOnExpression(
        "${app.keep-alive.enabled:true} and '${app.keep-alive.url:}' != ''")
public class KeepAlivePinger {

    private static final int ALERT_THRESHOLD = 3;

    private final HttpClient client = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();
    private final URI target;
    private final AtomicInteger consecutiveFailures = new AtomicInteger();

    public KeepAlivePinger(@Value("${app.keep-alive.url}") String baseUrl) {
        String base = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.target = URI.create(base + "/api/health/live");
        log.info("Keep-alive pinger enabled: {}", target);
    }

    @Scheduled(
            initialDelayString = "${app.keep-alive.initial-delay:PT1M}",
            fixedDelayString = "${app.keep-alive.interval:PT10M}")
    public void ping() {
        HttpRequest request = HttpRequest.newBuilder(target)
                .timeout(Duration.ofSeconds(20))
                .header("User-Agent", "expense-tracker-keepalive")
                .GET()
                .build();
        try {
            HttpResponse<Void> response = client.send(request, HttpResponse.BodyHandlers.discarding());
            if (response.statusCode() >= 400) {
                recordFailure("HTTP " + response.statusCode());
            } else {
                int recoveredFrom = consecutiveFailures.getAndSet(0);
                if (recoveredFrom >= ALERT_THRESHOLD) {
                    log.info("Keep-alive ping recovered after {} failure(s)", recoveredFrom);
                } else {
                    log.debug("Keep-alive ping OK ({})", response.statusCode());
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            recordFailure(e.toString());
        }
    }

    public int getConsecutiveFailures() {
        return consecutiveFailures.get();
    }

    private void recordFailure(String reason) {
        int failures = consecutiveFailures.incrementAndGet();
        if (failures >= ALERT_THRESHOLD) {
            log.error("Keep-alive ping failed {} consecutive time(s): {}", failures, reason);
        } else {
            log.warn("Keep-alive ping failed (attempt {}): {}", failures, reason);
        }
    }
}

package com.soham.expencetracker.config;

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

/**
 * Keeps the Render free instance awake.
 *
 * Render spins a free web service down after 15 minutes without inbound
 * traffic, and the next request then waits for a cold start. This task
 * calls the service's own PUBLIC url (through Render's proxy, so it counts
 * as inbound traffic) every few minutes, hitting the DB-free /api/health.
 *
 * Only active when a public url is known: Render injects RENDER_EXTERNAL_URL
 * automatically; KEEP_ALIVE_URL overrides it. Locally neither is set, so
 * nothing is scheduled. Set KEEP_ALIVE_ENABLED=false to switch it off.
 */
@Slf4j
@Configuration
@EnableScheduling
@ConditionalOnExpression(
        "${app.keep-alive.enabled:true} and '${app.keep-alive.url:}' != ''")
public class KeepAlivePinger {

    private final HttpClient client = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();
    private final URI target;

    public KeepAlivePinger(@Value("${app.keep-alive.url}") String baseUrl) {
        String base = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.target = URI.create(base + "/api/health");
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
                log.warn("Keep-alive ping got HTTP {}", response.statusCode());
            } else {
                log.debug("Keep-alive ping OK ({})", response.statusCode());
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            // Never let a failed ping bubble up - just try again next tick.
            log.warn("Keep-alive ping failed: {}", e.toString());
        }
    }
}

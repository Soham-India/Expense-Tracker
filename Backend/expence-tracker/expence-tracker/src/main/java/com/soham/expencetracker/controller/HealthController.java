package com.soham.expencetracker.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Public liveness probe used by Render's health check and the keep-alive
 * pinger. Deliberately touches nothing (no DB, no auth) so it costs
 * almost nothing and never wakes the database.
 */
@RestController
@RequestMapping("/api/health")
public class HealthController {

    private static final Map<String, String> UP = Map.of("status", "UP");

    @GetMapping
    public Map<String, String> health() {
        return UP;
    }
}

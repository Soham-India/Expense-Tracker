package com.soham.expensetracker.service;

import com.soham.expensetracker.exception.InvalidRequestException;
import com.soham.expensetracker.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.UUID;

/**
 * Resolves "today" and "current month" in the authenticated user's configured
 * time zone using an injected {@link Clock} (M9).
 */
@Service
@RequiredArgsConstructor
public class UserTimeService {

    public static final String DEFAULT_TIMEZONE = "UTC";

    private final UserRepository userRepository;
    private final Clock clock;

    public ZoneId zoneFor(UUID userId) {
        if (userId == null) {
            return ZoneOffset.UTC;
        }
        String raw = userRepository.findTimezoneById(userId).orElse(DEFAULT_TIMEZONE);
        if (raw == null || raw.isBlank()) {
            return ZoneOffset.UTC;
        }
        try {
            return ZoneId.of(raw);
        } catch (DateTimeException e) {
            return ZoneOffset.UTC;
        }
    }

    public LocalDate todayFor(UUID userId) {
        return LocalDate.now(clock.withZone(zoneFor(userId)));
    }

    public YearMonth currentMonthFor(UUID userId) {
        return YearMonth.from(todayFor(userId));
    }

    /** Returns null when no zone was given, so it can still be filled in later. */
    public static String normalizeTimezone(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String trimmed = raw.trim();
        if (trimmed.length() > 64) {
            throw new InvalidRequestException("Time zone must be at most 64 characters");
        }
        try {
            return ZoneId.of(trimmed).getId();
        } catch (DateTimeException e) {
            throw new InvalidRequestException("Invalid time zone: " + trimmed);
        }
    }
}


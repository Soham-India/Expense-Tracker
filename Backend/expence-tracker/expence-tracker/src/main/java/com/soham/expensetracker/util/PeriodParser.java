package com.soham.expensetracker.util;

import com.soham.expensetracker.exception.InvalidRequestException;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;

/**
 * Shared period/date parameter parsing and input string normalization
 * helpers reused across domain services and reporting engines.
 */
public final class PeriodParser {

    private PeriodParser() {
    }

    public static YearMonth parseOptionalMonth(String raw) {
        if (raw == null || raw.isBlank()) {
            return YearMonth.now();
        }
        return parseRequiredMonth(raw);
    }

    public static YearMonth parseRequiredMonth(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new InvalidRequestException("month must be in yyyy-MM format");
        }
        try {
            return YearMonth.parse(raw.trim());
        } catch (DateTimeParseException e) {
            throw new InvalidRequestException("month must be in yyyy-MM format");
        }
    }

    public static LocalDate parseReportDateRef(String ref) {
        if (rawIsBlank(ref)) {
            return LocalDate.now();
        }
        try {
            return LocalDate.parse(ref.trim());
        } catch (DateTimeParseException e) {
            throw new InvalidRequestException("ref must be a date in yyyy-MM-dd format for weekly reports");
        }
    }

    public static YearMonth parseReportMonthRef(String ref) {
        if (rawIsBlank(ref)) {
            return YearMonth.now();
        }
        String trimmed = ref.trim();
        try {
            return YearMonth.parse(trimmed.length() > 7 ? trimmed.substring(0, 7) : trimmed);
        } catch (DateTimeParseException e) {
            throw new InvalidRequestException("ref must be in yyyy-MM format for monthly reports");
        }
    }

    public static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static boolean rawIsBlank(String value) {
        return value == null || value.isBlank();
    }
}

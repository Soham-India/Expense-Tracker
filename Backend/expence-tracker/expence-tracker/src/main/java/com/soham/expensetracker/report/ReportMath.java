package com.soham.expensetracker.report;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.ToLongFunction;

/**
 * Shared report math per PRD §31: zero-denominator safety, percentages,
 * alphabetical tie-breaking (§15), burn-rate verdicts and week bucketing.
 */
public final class ReportMath {

    private ReportMath() {
    }

    public static BigDecimal pct(BigDecimal part, BigDecimal whole) {
        if (whole == null || whole.signum() <= 0) {
            return null;
        }
        return part.multiply(BigDecimal.valueOf(100)).divide(whole, 1, RoundingMode.HALF_UP);
    }

    public static BigDecimal pct(long part, long whole) {
        return whole <= 0 ? null
                : BigDecimal.valueOf(part * 100L).divide(BigDecimal.valueOf(whole), 1, RoundingMode.HALF_UP);
    }

    /**
     * §15 tie rule: equal values are broken by alphabetical order of the
     * name — the alphabetically FIRST name wins in both directions.
     */
    public static <T> T maxByAmountThenName(List<T> items,
                                            Function<T, BigDecimal> amount,
                                            Function<T, String> name) {
        return items.stream()
                .max(Comparator.comparing(amount)
                        .thenComparing(name, Comparator.reverseOrder()))
                .orElse(null);
    }

    public static <T> T minByAmountThenName(List<T> items,
                                            Function<T, BigDecimal> amount,
                                            Function<T, String> name) {
        return items.stream()
                .min(Comparator.comparing(amount).thenComparing(name))
                .orElse(null);
    }

    public static <T> T maxByCountThenName(List<T> items,
                                           ToLongFunction<T> count,
                                           Function<T, String> name) {
        return items.stream()
                .max(Comparator.comparingLong(count)
                        .thenComparing(name, Comparator.reverseOrder()))
                .orElse(null);
    }

    /**
     * §16.1 burn-rate verdict: compares elapsed month progress with the
     * percentage of budget already used.
     */
    public static String burnVerdict(BigDecimal usedPercent, BigDecimal elapsedPercent) {
        if (usedPercent == null || elapsedPercent == null) {
            return "not enough data";
        }
        int diff = usedPercent.subtract(elapsedPercent).intValue();
        if (diff > 5) {
            return "ahead of the month";
        }
        if (diff < -5) {
            return "behind the month";
        }
        return "roughly on track";
    }

    public static final int MIN_PROJECTION_ELAPSED_DAYS = 4;

    /** An entry this many times larger than the rest of its category is a one-off, not a daily habit. */
    private static final BigDecimal ONE_OFF_FACTOR = BigDecimal.valueOf(3);

    public record DatedAmount(LocalDate date, BigDecimal amount) {
    }

    /**
     * Total of the entries in one category that repeat and so may be extrapolated (M7).
     * Rent paid once, or dwarfing the other entries, is left out: it must be counted
     * once instead of being multiplied by the days in the month.
     */
    public static BigDecimal repeatingTotal(List<DatedAmount> entries) {
        List<DatedAmount> rest = new ArrayList<>(entries);
        rest.sort(Comparator.comparing(DatedAmount::amount).reversed());
        BigDecimal total = rest.stream().map(DatedAmount::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        while (!rest.isEmpty()) {
            BigDecimal largest = rest.get(0).amount();
            BigDecimal others = total.subtract(largest);
            if (largest.compareTo(others.multiply(ONE_OFF_FACTOR)) <= 0) {
                break;
            }
            rest.remove(0);
            total = others;
        }
        return rest.stream().map(DatedAmount::date).distinct().count() < 2 ? BigDecimal.ZERO : total;
    }

    /**
     * §16.2 projection: average daily repeating outgoing up to today × days in month,
     * plus amounts counted once: one-off entries so far and entries dated after today.
     * Hidden (returns null) early in the month (&lt; 4 days elapsed) or for future
     * months so day-1 entries are never extrapolated by 31× (M7).
     */
    public static BigDecimal projectMonthEnd(BigDecimal repeatingToDate,
                                             BigDecimal countedOnce,
                                             LocalDate periodStart,
                                             LocalDate periodEnd,
                                             LocalDate today) {
        BigDecimal toDate = repeatingToDate == null ? BigDecimal.ZERO : repeatingToDate;
        BigDecimal once = countedOnce == null ? BigDecimal.ZERO : countedOnce;
        if (today.isAfter(periodEnd)) {
            return toDate.add(once).setScale(2, RoundingMode.HALF_UP);
        }
        if (today.isBefore(periodStart)) {
            return null;
        }
        long daysInMonth = periodEnd.toEpochDay() - periodStart.toEpochDay() + 1;
        long elapsed = today.toEpochDay() - periodStart.toEpochDay() + 1;
        if (elapsed < MIN_PROJECTION_ELAPSED_DAYS) {
            return null;
        }
        BigDecimal extrapolated = BigDecimal.ZERO;
        if (toDate.signum() > 0) {
            BigDecimal avgPerDay = toDate.divide(BigDecimal.valueOf(elapsed), 4, RoundingMode.HALF_UP);
            extrapolated = avgPerDay.multiply(BigDecimal.valueOf(daysInMonth));
        }
        return extrapolated.add(once).setScale(2, RoundingMode.HALF_UP);
    }

    /** Convenience overload when all outgoing so far is up to today with no future entries. */
    public static BigDecimal projectMonthEnd(BigDecimal outgoingSoFar, LocalDate periodStart,
                                             LocalDate periodEnd, LocalDate today) {
        return projectMonthEnd(outgoingSoFar, BigDecimal.ZERO, periodStart, periodEnd, today);
    }

    /**
     * Buckets a month into Monday-start weeks clipped to the month.
     */
    public static List<ReportPeriod> weekBuckets(ReportPeriod month) {
        var buckets = new java.util.ArrayList<ReportPeriod>();
        LocalDate cursor = month.start();
        while (!cursor.isAfter(month.end())) {
            LocalDate weekStart = cursor.with(java.time.temporal.TemporalAdjusters
                    .previousOrSame(DayOfWeek.MONDAY));
            LocalDate bucketStart = weekStart.isBefore(month.start()) ? month.start() : weekStart;
            LocalDate bucketEnd = weekStart.plusDays(6);
            if (bucketEnd.isAfter(month.end())) {
                bucketEnd = month.end();
            }
            buckets.add(new ReportPeriod(bucketStart, bucketEnd));
            cursor = bucketEnd.plusDays(1);
        }
        return buckets;
    }

    public static BigDecimal sum(Map<?, BigDecimal> amounts) {
        return amounts.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /**
     * Top-N by amount descending, ties broken by most recent date first.
     */
    public static <T> List<T> topByAmountDesc(List<T> items, Function<T, BigDecimal> amount,
                                              Function<T, LocalDate> date, int limit) {
        return items.stream()
                .sorted(Comparator.comparing(amount).reversed()
                        .thenComparing(date, Comparator.reverseOrder()))
                .limit(limit)
                .toList();
    }
}

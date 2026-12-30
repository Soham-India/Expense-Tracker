package com.soham.expensetracker.service;

import com.soham.expensetracker.exception.InvalidRequestException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

/**
 * Pure split-math per PRD §7.6:
 *  - Share distribution floors every exact share to cents, then distributes
 *    the leftover cents by largest fractional remainder (ties broken by the
 *    participant's order in the request), using exact BigDecimal arithmetic.
 *  - Ledger pairing zeroes out net = paid − share by greedily matching the
 *    largest debtor against the largest creditor.
 */
public final class SplitAlgorithms {

    private static final int CENTS = 2;
    private static final int MAX_MONEY_INTEGER_DIGITS = 12;

    private SplitAlgorithms() {
    }

    public record LedgerEntry(UUID debtorId, UUID creditorId, BigDecimal amount) {
    }

    public static List<BigDecimal> distributeEqual(BigDecimal total, int personCount) {
        if (personCount <= 0) {
            throw new InvalidRequestException("At least one participant is required");
        }
        return distributeByUnits(total, java.util.Collections.nCopies(personCount, BigDecimal.ONE));
    }

    public static List<BigDecimal> distributeExact(BigDecimal total, List<BigDecimal> exactShares) {
        requireScale(total, MAX_MONEY_INTEGER_DIGITS, CENTS, "Total amount");
        if (exactShares == null || exactShares.isEmpty()) {
            throw new InvalidRequestException("At least one participant is required");
        }
        for (BigDecimal share : exactShares) {
            requireScale(share, MAX_MONEY_INTEGER_DIGITS, CENTS, "Exact share");
        }
        BigDecimal sum = exactShares.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        if (sum.compareTo(total) != 0) {
            throw new InvalidRequestException(
                    "EXACT shares (" + sum + ") must add up to the total amount (" + total + ")");
        }
        return exactShares.stream()
                .map(v -> v.setScale(CENTS, RoundingMode.UNNECESSARY))
                .toList();
    }

    public static List<BigDecimal> distributePercentage(BigDecimal total, List<BigDecimal> percentages) {
        requireScale(total, MAX_MONEY_INTEGER_DIGITS, CENTS, "Total amount");
        if (percentages == null || percentages.isEmpty()) {
            throw new InvalidRequestException("At least one participant is required");
        }
        for (BigDecimal pct : percentages) {
            requireScale(pct, 3, 3, "Percentage share");
        }
        BigDecimal sum = percentages.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        if (sum.compareTo(new BigDecimal("100")) != 0) {
            throw new InvalidRequestException(
                    "PERCENTAGE shares must add up to exactly 100% (got " + sum + "%)");
        }
        return distributeByWeights(total, percentages, sum);
    }

    public static List<BigDecimal> distributeByUnits(BigDecimal total, List<BigDecimal> units) {
        requireScale(total, MAX_MONEY_INTEGER_DIGITS, CENTS, "Total amount");
        if (units == null || units.isEmpty()) {
            throw new InvalidRequestException("At least one participant is required");
        }
        for (BigDecimal unit : units) {
            requireScale(unit, 7, 3, "Unit share");
        }
        BigDecimal unitSum = units.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        if (unitSum.signum() <= 0) {
            throw new InvalidRequestException("SHARE split requires at least one positive unit value");
        }
        return distributeByWeights(total, units, unitSum);
    }

    private static List<BigDecimal> distributeByWeights(BigDecimal total, List<BigDecimal> weights,
                                                        BigDecimal weightSum) {
        long totalCents = toCents(total);
        BigDecimal totalCentsBD = BigDecimal.valueOf(totalCents);
        List<Long> floored = new ArrayList<>(weights.size());
        List<BigDecimal> remainders = new ArrayList<>(weights.size());
        long assigned = 0;
        for (BigDecimal weight : weights) {
            BigDecimal[] divRem = totalCentsBD.multiply(weight).divideAndRemainder(weightSum);
            long floor = divRem[0].longValueExact();
            floored.add(floor);
            remainders.add(divRem[1]);
            assigned += floor;
        }
        long leftover = totalCents - assigned;
        List<Integer> order = new ArrayList<>(weights.size());
        for (int i = 0; i < floored.size(); i++) {
            order.add(i);
        }
        Comparator<Integer> byLargestRemainderThenIndex =
                Comparator.comparing((Integer i) -> remainders.get(i)).reversed()
                        .thenComparingInt(i -> i);
        order.sort(byLargestRemainderThenIndex);
        for (int i = 0; i < leftover; i++) {
            int idx = order.get(i % order.size());
            floored.set(idx, floored.get(idx) + 1);
        }
        return floored.stream().map(SplitAlgorithms::fromCents).toList();
    }

    /**
     * Greedy §7.6 pairing over net = paid − share. Returns immutable ledger
     * entries debtor → creditor that zero every net position.
     */
    public static List<LedgerEntry> greedyPairing(Map<UUID, BigDecimal> netByPerson) {
        TreeMap<UUID, BigDecimal> debtors = new TreeMap<>();
        TreeMap<UUID, BigDecimal> creditors = new TreeMap<>();
        netByPerson.forEach((person, net) -> {
            if (net.signum() < 0) {
                debtors.put(person, net.negate());
            } else if (net.signum() > 0) {
                creditors.put(person, net);
            }
        });

        List<Map.Entry<UUID, BigDecimal>> debtorList = sortedDesc(debtors);
        List<Map.Entry<UUID, BigDecimal>> creditorList = sortedDesc(creditors);

        List<LedgerEntry> entries = new ArrayList<>();
        int d = 0;
        int c = 0;
        while (d < debtorList.size() && c < creditorList.size()) {
            var debtor = debtorList.get(d);
            var creditor = creditorList.get(c);
            BigDecimal settled = debtor.getValue().min(creditor.getValue());
            if (settled.signum() > 0) {
                entries.add(new LedgerEntry(debtor.getKey(), creditor.getKey(), settled));
            }
            debtor.setValue(debtor.getValue().subtract(settled));
            creditor.setValue(creditor.getValue().subtract(settled));
            if (debtor.getValue().signum() == 0) {
                d++;
            }
            if (creditor.getValue().signum() == 0) {
                c++;
            }
        }
        return entries;
    }

    private static List<Map.Entry<UUID, BigDecimal>> sortedDesc(TreeMap<UUID, BigDecimal> map) {
        return map.entrySet().stream()
                .sorted(java.util.Map.Entry.<UUID, BigDecimal>comparingByValue().reversed())
                .collect(java.util.stream.Collectors.toCollection(ArrayList::new));
    }

    static void requireMoneyScale(BigDecimal value, String label) {
        requireScale(value, MAX_MONEY_INTEGER_DIGITS, CENTS, label);
    }

    private static void requireScale(BigDecimal value, int maxIntegerDigits,
                                     int maxFractionDigits, String label) {
        if (value == null || value.signum() < 0) {
            throw new InvalidRequestException(label + " must be non-negative");
        }
        BigDecimal stripped = value.stripTrailingZeros();
        int fractionDigits = Math.max(0, stripped.scale());
        int integerDigits = stripped.signum() == 0
                ? 1
                : stripped.precision() - stripped.scale();
        if (fractionDigits > maxFractionDigits || integerDigits > maxIntegerDigits) {
            throw new InvalidRequestException(label + " must have at most " + maxIntegerDigits
                    + " digits and " + maxFractionDigits + " decimal places");
        }
    }

    private static long toCents(BigDecimal amount) {
        return amount.setScale(CENTS, RoundingMode.UNNECESSARY).movePointRight(CENTS).longValueExact();
    }

    private static BigDecimal fromCents(long cents) {
        return BigDecimal.valueOf(cents, CENTS);
    }
}

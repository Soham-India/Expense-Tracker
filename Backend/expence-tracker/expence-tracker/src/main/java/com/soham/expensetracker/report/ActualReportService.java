package com.soham.expensetracker.report;

import com.soham.expensetracker.entity.AccountEntity;
import com.soham.expensetracker.entity.ActualTransactionEntity;
import com.soham.expensetracker.entity.ActualTxnType;
import com.soham.expensetracker.repository.AccountRepository;
import com.soham.expensetracker.repository.ActualTransactionRepository;
import com.soham.expensetracker.service.UserTimeService;
import com.soham.expensetracker.util.PeriodParser;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 💳 Actual reporting engine (§17 weekly, §18 monthly). Never computes
 * Ideal budget figures; account balances appear only where starting
 * balances exist (§6.6).
 */
@Service
@RequiredArgsConstructor
public class ActualReportService {

    private static final String UNCATEGORIZED = "Uncategorized";

    private final ActualTransactionRepository transactionRepository;
    private final AccountRepository accountRepository;
    private final UserTimeService userTimeService;

    @Transactional(readOnly = true)
    public ActualWeeklyReport weekly(UUID userId, String ref) {
        LocalDate today = userTimeService.todayFor(userId);
        ReportPeriod week = ReportPeriod.weekly(PeriodParser.parseReportDateRef(ref, () -> today));
        List<ActualTransactionEntity> txns = fetch(userId, week.start(), week.end());

        BigDecimal moneyIn = sumByType(txns, ActualTxnType.INCOMING);
        BigDecimal moneyOut = sumByType(txns, ActualTxnType.OUTGOING);

        return new ActualWeeklyReport(
                week.start(),
                week.end(),
                moneyIn,
                moneyOut,
                moneyIn.subtract(moneyOut),
                sideBreakdown(txns, ActualTxnType.INCOMING),
                sideBreakdown(txns, ActualTxnType.OUTGOING),
                methodBreakdown(txns),
                dailyFlows(txns, week.start(), week.end()));
    }

    @Transactional(readOnly = true)
    public ActualMonthlyReport monthly(UUID userId, String ref) {
        LocalDate today = userTimeService.todayFor(userId);
        YearMonth month = PeriodParser.parseReportMonthRef(ref, YearMonth.from(today));
        ReportPeriod period = ReportPeriod.monthly(month.atDay(1));
        YearMonth startMonth = month.minusMonths(5);
        ReportPeriod span = ReportPeriod.monthly(startMonth.atDay(1));

        List<ActualTransactionEntity> windowTxns = fetch(userId, span.start(), period.end());
        List<ActualTransactionEntity> txns = windowTxns.stream()
                .filter(t -> period.contains(t.getTxnDate()))
                .toList();

        BigDecimal moneyIn = sumByType(txns, ActualTxnType.INCOMING);
        BigDecimal moneyOut = sumByType(txns, ActualTxnType.OUTGOING);

        // M11 & M12: closing account balance as of period end (capped at today)
        LocalDate asOf = period.end().isAfter(today) ? today : period.end();
        List<AccountEntity> accounts = accountRepository.findByUserIdOrderByNameAsc(userId);
        Map<UUID, ActualTransactionRepository.AccountMovementProjection> movementsByAccount = new HashMap<>();
        for (var movement : transactionRepository.summarizeAccountMovements(userId, asOf)) {
            movementsByAccount.put(movement.getAccountId(), movement);
        }
        boolean allConfigured = !accounts.isEmpty() && accounts.stream()
                .allMatch(a -> a.getStartingBalance() != null);
        List<ActualMonthlyReport.AccountSlice> accountSlices = accounts.stream()
                .map(account -> accountSlice(txns, account, movementsByAccount.get(account.getId())))
                .toList();

        var comparison = previousComparison(month, period, today, txns, windowTxns);

        ActualMonthlyReport.SideAnalysis incomeAnalysis = sideAnalysis(txns, ActualTxnType.INCOMING, moneyIn);
        ActualMonthlyReport.SideAnalysis expenseAnalysis = sideAnalysis(txns, ActualTxnType.OUTGOING, moneyOut);
        List<ActualMonthlyReport.CategorySlice> categories = expenseAnalysis.byCategory();
        List<ActualMonthlyReport.CashFlowTrend> trends = cashFlowTrends(startMonth, month, windowTxns);
        List<ActualMonthlyReport.CategoryTrend> categoryTrends = categoryTrends(startMonth, month, windowTxns);

        return new ActualMonthlyReport(
                month.toString(),
                asOf,
                new ActualMonthlyReport.CashFlowOverview(moneyIn, moneyOut,
                        moneyIn.subtract(moneyOut), txns.size()),
                incomeAnalysis,
                expenseAnalysis,
                categories,
                accountSlices,
                allConfigured,
                methodBreakdown(txns).stream()
                        .map(m -> new ActualMonthlyReport.MethodSlice(m.method(), m.amount(), m.txnCount()))
                        .toList(),
                new ActualMonthlyReport.TransactionCounts(
                        txns.size(),
                        countByType(txns, ActualTxnType.INCOMING),
                        countByType(txns, ActualTxnType.OUTGOING),
                        countByType(txns, ActualTxnType.TRANSFER)),
                dailyFlows(txns, period.start(), period.end()).stream()
                        .map(d -> new ActualMonthlyReport.DailyFlow(d.date(), d.inflow(),
                                d.outflow(), d.net()))
                        .toList(),
                largestTransactions(txns),
                comparison,
                categoryTrends,
                trends,
                buildInsights(moneyIn, moneyOut, categories, txns, comparison, allConfigured));
    }

    // ------------------------------------------------------------------

    private List<ActualTransactionEntity> fetch(UUID userId, LocalDate start, LocalDate end) {
        return transactionRepository.findByUserIdAndTxnDateBetweenOrderByTxnDateDescIdDesc(userId, start, end);
    }

    private BigDecimal sumByType(List<ActualTransactionEntity> txns, ActualTxnType type) {
        return txns.stream().filter(t -> t.getType() == type)
                .map(ActualTransactionEntity::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private long countByType(List<ActualTransactionEntity> txns, ActualTxnType type) {
        return txns.stream().filter(t -> t.getType() == type).count();
    }

    private String nameOf(ActualTransactionEntity txn) {
        return txn.getCategory() != null ? txn.getCategory().getName() : UNCATEGORIZED;
    }

    private List<ActualWeeklyReport.CategorySlice> sideBreakdown(List<ActualTransactionEntity> txns,
                                                                 ActualTxnType type) {
        Map<String, List<ActualTransactionEntity>> byName = new LinkedHashMap<>();
        txns.stream().filter(t -> t.getType() == type)
                .forEach(t -> byName.computeIfAbsent(nameOf(t), k -> new ArrayList<>()).add(t));
        return byName.entrySet().stream()
                .map(e -> new ActualWeeklyReport.CategorySlice(e.getKey(),
                        e.getValue().stream().map(ActualTransactionEntity::getAmount)
                                .reduce(BigDecimal.ZERO, BigDecimal::add),
                        e.getValue().size()))
                .sorted(Comparator.comparing(ActualWeeklyReport.CategorySlice::amount).reversed()
                        .thenComparing(ActualWeeklyReport.CategorySlice::name))
                .toList();
    }

    private List<ActualWeeklyReport.MethodSlice> methodBreakdown(List<ActualTransactionEntity> txns) {
        // M16: count outgoing spending only so income does not inflate payment-method spend totals
        Map<String, List<ActualTransactionEntity>> byMethod = new LinkedHashMap<>();
        txns.stream()
                .filter(t -> t.getType() == ActualTxnType.OUTGOING && t.getPaymentMethod() != null)
                .forEach(t -> byMethod.computeIfAbsent(t.getPaymentMethod().name(),
                        k -> new ArrayList<>()).add(t));
        return byMethod.entrySet().stream()
                .map(e -> new ActualWeeklyReport.MethodSlice(e.getKey(),
                        e.getValue().stream().map(ActualTransactionEntity::getAmount)
                                .reduce(BigDecimal.ZERO, BigDecimal::add),
                        e.getValue().size()))
                .sorted(Comparator.comparing(ActualWeeklyReport.MethodSlice::amount).reversed()
                        .thenComparing(ActualWeeklyReport.MethodSlice::method))
                .toList();
    }

    private List<ActualWeeklyReport.DailyFlow> dailyFlows(List<ActualTransactionEntity> txns,
                                                          LocalDate start, LocalDate end) {
        Map<LocalDate, BigDecimal[]> byDay = new LinkedHashMap<>();
        for (LocalDate d = start; !d.isAfter(end); d = d.plusDays(1)) {
            byDay.put(d, new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO});
        }
        for (ActualTransactionEntity t : txns) {
            if (t.getType() == ActualTxnType.TRANSFER) {
                continue;
            }
            BigDecimal[] bucket = byDay.get(t.getTxnDate());
            if (bucket == null) {
                continue;
            }
            if (t.getType() == ActualTxnType.INCOMING) {
                bucket[0] = bucket[0].add(t.getAmount());
            } else {
                bucket[1] = bucket[1].add(t.getAmount());
            }
        }
        return byDay.entrySet().stream()
                .map(e -> new ActualWeeklyReport.DailyFlow(e.getKey(), e.getValue()[0],
                        e.getValue()[1], e.getValue()[0].subtract(e.getValue()[1])))
                .toList();
    }

    private ActualMonthlyReport.SideAnalysis sideAnalysis(List<ActualTransactionEntity> txns,
                                                          ActualTxnType type, BigDecimal total) {
        List<ActualTransactionEntity> side = txns.stream().filter(t -> t.getType() == type).toList();
        List<ActualWeeklyReport.CategorySlice> breakdown = sideBreakdown(txns, type);
        ActualTransactionEntity largest = ReportMath.maxByAmountThenName(side,
                ActualTransactionEntity::getAmount,
                t -> t.getDescription() != null ? t.getDescription() : "");
        return new ActualMonthlyReport.SideAnalysis(total, side.size(),
                largest != null ? largest.getAmount() : null,
                largest != null ? largest.getDescription() : null,
                breakdown.stream()
                        .map(s -> new ActualMonthlyReport.CategorySlice(s.name(), s.amount(),
                                s.txnCount(), ReportMath.pct(s.amount(), total)))
                        .toList());
    }

    private ActualMonthlyReport.AccountSlice accountSlice(
            List<ActualTransactionEntity> txns,
            AccountEntity account,
            ActualTransactionRepository.AccountMovementProjection lifetimeMovement) {
        BigDecimal inflow = BigDecimal.ZERO;
        BigDecimal outflow = BigDecimal.ZERO;
        for (ActualTransactionEntity t : txns) {
            boolean fromAccount = t.getAccount() != null && account.getId().equals(t.getAccount().getId());
            boolean toAccount = t.getTransferToAccount() != null
                    && account.getId().equals(t.getTransferToAccount().getId());
            if (t.getType() == ActualTxnType.INCOMING && fromAccount) {
                inflow = inflow.add(t.getAmount());
            } else if (t.getType() == ActualTxnType.OUTGOING && fromAccount) {
                outflow = outflow.add(t.getAmount());
            } else if (t.getType() == ActualTxnType.TRANSFER) {
                if (fromAccount) {
                    outflow = outflow.add(t.getAmount());
                } else if (toAccount) {
                    inflow = inflow.add(t.getAmount());
                }
            }
        }
        BigDecimal totalInflow = lifetimeMovement != null && lifetimeMovement.getTotalInflow() != null
                ? lifetimeMovement.getTotalInflow() : BigDecimal.ZERO;
        BigDecimal totalOutflow = lifetimeMovement != null && lifetimeMovement.getTotalOutflow() != null
                ? lifetimeMovement.getTotalOutflow() : BigDecimal.ZERO;
        BigDecimal currentBalance = account.getStartingBalance() == null ? null
                : account.getStartingBalance().add(totalInflow).subtract(totalOutflow);
        return new ActualMonthlyReport.AccountSlice(account.getId(), account.getName(),
                account.getAccountType().name(), inflow, outflow, inflow.subtract(outflow),
                account.getStartingBalance(), currentBalance);
    }

    private List<ActualMonthlyReport.LargeTransaction> largestTransactions(
            List<ActualTransactionEntity> txns) {
        return ReportMath.topByAmountDesc(txns,
                ActualTransactionEntity::getAmount,
                ActualTransactionEntity::getTxnDate,
                5)
                .stream()
                .map(t -> new ActualMonthlyReport.LargeTransaction(t.getId(), t.getType().name(),
                        t.getAmount(), t.getDescription(), t.getTxnDate()))
                .toList();
    }

    private ActualMonthlyReport.PreviousComparison previousComparison(
            YearMonth month,
            ReportPeriod period,
            LocalDate today,
            List<ActualTransactionEntity> currentTxns,
            List<ActualTransactionEntity> windowTxns) {
        YearMonth prev = month.minusMonths(1);
        ReportPeriod prevPeriod = ReportPeriod.monthly(prev.atDay(1));

        boolean isCurrentMonth = !today.isBefore(period.start()) && !today.isAfter(period.end());
        boolean isFutureMonth = today.isBefore(period.start());

        if (isCurrentMonth) {
            int daysElapsed = today.getDayOfMonth();
            LocalDate prevCutoff = prev.atDay(Math.min(daysElapsed, prev.lengthOfMonth()));
            ReportPeriod prevMtd = new ReportPeriod(prevPeriod.start(), prevCutoff);
            List<ActualTransactionEntity> prevMtdTxns = windowTxns.stream()
                    .filter(t -> prevMtd.contains(t.getTxnDate()))
                    .toList();
            List<ActualTransactionEntity> currMtdTxns = currentTxns.stream()
                    .filter(t -> !t.getTxnDate().isAfter(today))
                    .toList();
            BigDecimal prevIn = sumByType(prevMtdTxns, ActualTxnType.INCOMING);
            BigDecimal prevOut = sumByType(prevMtdTxns, ActualTxnType.OUTGOING);
            BigDecimal currIn = sumByType(currMtdTxns, ActualTxnType.INCOMING);
            BigDecimal currOut = sumByType(currMtdTxns, ActualTxnType.OUTGOING);
            return new ActualMonthlyReport.PreviousComparison(
                    prev.toString(), prevIn, prevOut,
                    currIn.subtract(prevIn), currOut.subtract(prevOut),
                    true, daysElapsed);
        }

        List<ActualTransactionEntity> prevTxns = windowTxns.stream()
                .filter(t -> prevPeriod.contains(t.getTxnDate()))
                .toList();
        BigDecimal prevIn = sumByType(prevTxns, ActualTxnType.INCOMING);
        BigDecimal prevOut = sumByType(prevTxns, ActualTxnType.OUTGOING);
        if (isFutureMonth) {
            return new ActualMonthlyReport.PreviousComparison(
                    prev.toString(), prevIn, prevOut, null, null, false, 0);
        }
        BigDecimal currIn = sumByType(currentTxns, ActualTxnType.INCOMING);
        BigDecimal currOut = sumByType(currentTxns, ActualTxnType.OUTGOING);
        return new ActualMonthlyReport.PreviousComparison(
                prev.toString(), prevIn, prevOut,
                currIn.subtract(prevIn), currOut.subtract(prevOut),
                false, null);
    }

    private List<ActualMonthlyReport.CashFlowTrend> cashFlowTrends(
            YearMonth startMonth, YearMonth endMonth, List<ActualTransactionEntity> windowTxns) {
        Map<YearMonth, BigDecimal[]> byMonth = new LinkedHashMap<>();
        for (YearMonth m = startMonth; !m.isAfter(endMonth); m = m.plusMonths(1)) {
            byMonth.put(m, new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO});
        }
        for (ActualTransactionEntity t : windowTxns) {
            BigDecimal[] bucket = byMonth.get(YearMonth.from(t.getTxnDate()));
            if (bucket == null) {
                continue;
            }
            if (t.getType() == ActualTxnType.INCOMING) {
                bucket[0] = bucket[0].add(t.getAmount());
            } else if (t.getType() == ActualTxnType.OUTGOING) {
                bucket[1] = bucket[1].add(t.getAmount());
            }
        }
        return byMonth.entrySet().stream()
                .map(e -> new ActualMonthlyReport.CashFlowTrend(
                        e.getKey().toString(),
                        e.getValue()[0],
                        e.getValue()[1],
                        e.getValue()[0].subtract(e.getValue()[1])))
                .toList();
    }

    private List<ActualMonthlyReport.CategoryTrend> categoryTrends(
            YearMonth startMonth, YearMonth endMonth, List<ActualTransactionEntity> txns) {
        Map<String, Map<YearMonth, BigDecimal>> byCategory = new LinkedHashMap<>();
        for (ActualTransactionEntity t : txns) {
            if (t.getType() != ActualTxnType.OUTGOING) {
                continue;
            }
            byCategory.computeIfAbsent(nameOf(t), k -> new LinkedHashMap<>())
                    .merge(YearMonth.from(t.getTxnDate()), t.getAmount(), BigDecimal::add);
        }
        List<YearMonth> months = new ArrayList<>();
        for (YearMonth m = startMonth; !m.isAfter(endMonth); m = m.plusMonths(1)) {
            months.add(m);
        }
        return byCategory.entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .map(e -> new ActualMonthlyReport.CategoryTrend(e.getKey(), months.stream()
                        .map(m -> new ActualMonthlyReport.CategoryTrend.MonthPoint(m.toString(),
                                e.getValue().getOrDefault(m, BigDecimal.ZERO)))
                        .toList()))
                .toList();
    }

    private List<String> buildInsights(BigDecimal moneyIn, BigDecimal moneyOut,
                                       List<ActualMonthlyReport.CategorySlice> categories,
                                       List<ActualTransactionEntity> txns,
                                       ActualMonthlyReport.PreviousComparison comparison,
                                       boolean allConfigured) {
        List<String> insights = new ArrayList<>();
        BigDecimal net = moneyIn.subtract(moneyOut);
        insights.add("Net cash flow for the month: " + net + " (in " + moneyIn + ", out " + moneyOut + ").");
        if (moneyIn.signum() > 0) {
            insights.add("You kept " + ReportMath.pct(net.max(BigDecimal.ZERO), moneyIn)
                    + "% of your real income this month.");
        }
        if (!categories.isEmpty()) {
            insights.add("'" + categories.get(0).name() + "' was your largest expense category at "
                    + categories.get(0).amount() + ".");
        }
        long transfers = countByType(txns, ActualTxnType.TRANSFER);
        if (transfers > 0) {
            insights.add(transfers + " transfer" + (transfers == 1 ? "" : "s") + " recorded — "
                    + "excluded from income and expense totals.");
        }
        if (comparison.previousOut() != null && comparison.previousOut().signum() > 0
                && !Integer.valueOf(0).equals(comparison.comparedDays())) {
            BigDecimal delta = comparison.outDelta() != null
                    ? comparison.outDelta()
                    : moneyOut.subtract(comparison.previousOut());
            if (comparison.monthToDate()) {
                insights.add("Real outflow through day " + comparison.comparedDays() + " was "
                        + delta.abs() + " " + (delta.signum() > 0 ? "higher" : "lower")
                        + " than the same period in " + comparison.previousMonth() + " (month to date).");
            } else {
                insights.add("Real outflow was " + delta.abs() + " "
                        + (delta.signum() > 0 ? "higher" : "lower") + " than " + comparison.previousMonth() + ".");
            }
        }
        if (!allConfigured) {
            insights.add("Some accounts have no starting balance — balance figures are partial data.");
        }
        return insights;
    }
}

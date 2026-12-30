package com.soham.expensetracker.report;

import com.soham.expensetracker.dto.BalancesResponse;
import com.soham.expensetracker.entity.PersonEntity;
import com.soham.expensetracker.entity.SettlementEntity;
import com.soham.expensetracker.entity.SplitExpenseEntity;
import com.soham.expensetracker.entity.SplitParticipantEntity;
import com.soham.expensetracker.exception.ResourceNotFoundException;
import com.soham.expensetracker.repository.PersonRepository;
import com.soham.expensetracker.repository.SettlementRepository;
import com.soham.expensetracker.repository.SplitExpenseRepository;
import com.soham.expensetracker.repository.SplitParticipantRepository;
import com.soham.expensetracker.service.SplitAlgorithms;
import com.soham.expensetracker.service.SplitService;
import com.soham.expensetracker.service.UserTimeService;
import com.soham.expensetracker.util.PeriodParser;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * 🤝 Split reporting engine (§19 weekly, §20 monthly). Relationship
 * oriented: obligations, fronted money, settlement activity, groups and
 * trends. Balances are derived at read time (§7.6).
 */
@Service
@RequiredArgsConstructor
public class SplitReportService {

    private final SplitService splitService;
    private final PersonRepository personRepository;
    private final SplitExpenseRepository expenseRepository;
    private final SplitParticipantRepository participantRepository;
    private final SettlementRepository settlementRepository;
    private final UserTimeService userTimeService;

    @Transactional(readOnly = true)
    public SplitWeeklyReport weekly(UUID userId, String ref) {
        LocalDate today = userTimeService.todayFor(userId);
        ReportPeriod week = ReportPeriod.weekly(PeriodParser.parseReportDateRef(ref, () -> today));
        LocalDate asOf = week.end().isAfter(today) ? today : week.end();
        List<SplitExpenseEntity> expenses = expenseRepository
                .findByUserIdAndExpenseDateBetweenOrderByExpenseDateDescIdDesc(
                        userId, week.start(), week.end());
        List<SettlementEntity> settlements = settlementRepository
                .findByUserIdAndSettlementDateBetweenOrderBySettlementDateDescIdDesc(
                        userId, week.start(), week.end());

        PersonEntity self = selfPerson(userId);
        BigDecimal newTotal = expenses.stream()
                .map(SplitExpenseEntity::getTotalAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal paidByMe = settlements.stream()
                .filter(s -> s.getFromPerson().getId().equals(self.getId()))
                .map(SettlementEntity::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal receivedByMe = settlements.stream()
                .filter(s -> s.getToPerson().getId().equals(self.getId()))
                .map(SettlementEntity::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        // M11: compute balances as of period end (capped at today)
        BalancesResponse balances = splitService.balancesAsOf(userId, asOf);

        return new SplitWeeklyReport(
                week.start(),
                week.end(),
                asOf,
                expenses.size(),
                newTotal,
                settlements.size(),
                paidByMe,
                receivedByMe,
                balances.youOwe(),
                balances.owedToYou(),
                balances.netBalance(),
                // M3: negate so positive = owed to you, negative = you owe them
                balances.people().stream()
                        .map(p -> new SplitWeeklyReport.PersonStanding(p.personId(), p.personName(),
                                p.amount().negate()))
                        .toList());
    }

    @Transactional(readOnly = true)
    public SplitMonthlyReport monthly(UUID userId, String ref) {
        LocalDate today = userTimeService.todayFor(userId);
        YearMonth month = PeriodParser.parseReportMonthRef(ref, YearMonth.from(today));
        ReportPeriod period = ReportPeriod.monthly(month.atDay(1));
        LocalDate asOf = period.end().isAfter(today) ? today : period.end();
        YearMonth prev = month.minusMonths(1);
        ReportPeriod prevPeriod = ReportPeriod.monthly(prev.atDay(1));
        YearMonth startMonth = month.minusMonths(5);
        ReportPeriod span = ReportPeriod.monthly(startMonth.atDay(1));

        PersonEntity self = selfPerson(userId);
        // M11: balances and cumulative figures computed as of period end (capped at today)
        BalancesResponse balances = splitService.balancesAsOf(userId, asOf);

        List<SplitExpenseEntity> windowExpenses = expenseRepository
                .findByUserIdAndExpenseDateBetweenOrderByExpenseDateDescIdDesc(
                        userId, span.start(), period.end());
        List<SplitExpenseEntity> monthExpenses = windowExpenses.stream()
                .filter(e -> period.contains(e.getExpenseDate()))
                .toList();
        List<SplitExpenseEntity> prevExpenses = windowExpenses.stream()
                .filter(e -> prevPeriod.contains(e.getExpenseDate()))
                .toList();

        Map<UUID, List<SplitParticipantEntity>> participantsByExpense = participantsForExpenses(
                windowExpenses.stream().map(SplitExpenseEntity::getId).toList());

        Fronted fronted = frontedTotals(userId, self.getId(), asOf);

        BigDecimal monthExpenseTotal = monthExpenses.stream()
                .map(SplitExpenseEntity::getTotalAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        List<SettlementEntity> windowSettlements = settlementRepository
                .findByUserIdAndSettlementDateBetweenOrderBySettlementDateDescIdDesc(
                        userId, span.start(), period.end());
        List<SettlementEntity> monthSettlements = windowSettlements.stream()
                .filter(s -> period.contains(s.getSettlementDate()))
                .toList();
        List<SettlementEntity> prevSettlements = windowSettlements.stream()
                .filter(s -> prevPeriod.contains(s.getSettlementDate()))
                .toList();

        BigDecimal paidByMe = sumSettlements(monthSettlements, self.getId(), true);
        BigDecimal receivedByMe = sumSettlements(monthSettlements, self.getId(), false);

        List<SplitMonthlyReport.PersonBreakdown> personBreakdown = personBreakdown(
                userId, balances, monthExpenses, participantsByExpense);
        List<SplitMonthlyReport.GroupBreakdown> groupBreakdown = groupBreakdown(
                monthExpenses, participantsByExpense, self.getId());

        BigDecimal settledUpTo = settlementRepository.sumAmountPaidByPersonUpTo(userId, self.getId(), asOf);
        BigDecimal settlementRate = ReportMath.pct(settledUpTo,
                settledUpTo.add(balances.youOwe()));

        List<SplitMonthlyReport.DebtTrend> trends = debtTrends(
                startMonth, month, windowExpenses, windowSettlements, participantsByExpense, self.getId());

        return new SplitMonthlyReport(
                month.toString(),
                asOf,
                balances.youOwe(),
                balances.owedToYou(),
                balances.netBalance(),
                fronted.youFronted(),
                fronted.frontedForYou(),
                new SplitMonthlyReport.NewExpenses(monthExpenses.size(), monthExpenseTotal),
                new SplitMonthlyReport.SettlementActivity(monthSettlements.size(), paidByMe, receivedByMe),
                personBreakdown,
                groupBreakdown,
                balances.pairs().stream()
                        .map(p -> new SplitMonthlyReport.OutstandingPair(p.fromPersonId(),
                                p.fromPersonName(), p.toPersonId(), p.toPersonName(), p.amount()))
                        .toList(),
                settlementRate,
                new SplitMonthlyReport.PreviousComparison(prev.toString(),
                        (long) prevExpenses.size(),
                        prevExpenses.stream().map(SplitExpenseEntity::getTotalAmount)
                                .reduce(BigDecimal.ZERO, BigDecimal::add),
                        (long) prevSettlements.size(),
                        sumSettlements(prevSettlements, self.getId(), true)),
                trends,
                buildInsights(balances, monthExpenses, monthSettlements, month, asOf, today,
                        fronted, settlementRate));
    }

    // ------------------------------------------------------------------

    private PersonEntity selfPerson(UUID userId) {
        return personRepository.findByUserIdAndSelfTrue(userId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Self person record missing — re-registering is required"));
    }

    private Map<UUID, List<SplitParticipantEntity>> participantsForExpenses(Collection<UUID> expenseIds) {
        if (expenseIds.isEmpty()) {
            return Map.of();
        }
        return participantRepository.findBySplitExpenseIdInOrderByCreatedAtAscIdAsc(expenseIds).stream()
                .collect(Collectors.groupingBy(p -> p.getSplitExpense().getId()));
    }

    private Fronted frontedTotals(UUID userId, UUID selfId, LocalDate asOfDate) {
        var totals = participantRepository.summarizeFrontedTotalsUpTo(userId, selfId, asOfDate);
        return new Fronted(totals.getYouFronted(), totals.getFrontedForYou());
    }

    private record Fronted(BigDecimal youFronted, BigDecimal frontedForYou) {
    }

    private BigDecimal sumSettlements(List<SettlementEntity> settlements, UUID selfId,
                                      boolean paidByMe) {
        return settlements.stream()
                .filter(s -> (paidByMe
                        ? s.getFromPerson().getId().equals(selfId)
                        : s.getToPerson().getId().equals(selfId)))
                .map(SettlementEntity::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private List<SplitMonthlyReport.PersonBreakdown> personBreakdown(
            UUID userId, BalancesResponse balances, List<SplitExpenseEntity> monthExpenses,
            Map<UUID, List<SplitParticipantEntity>> participantsByExpense) {
        Map<UUID, Long> sharedCount = new HashMap<>();
        for (SplitExpenseEntity expense : monthExpenses) {
            for (SplitParticipantEntity p : participantsByExpense
                    .getOrDefault(expense.getId(), List.of())) {
                sharedCount.merge(p.getPerson().getId(), 1L, Long::sum);
            }
        }
        // M3: negate so positive = owed to you, negative = you owe them
        return balances.people().stream()
                .map(p -> new SplitMonthlyReport.PersonBreakdown(p.personId(), p.personName(),
                        p.amount().negate(), sharedCount.getOrDefault(p.personId(), 0L)))
                .sorted(java.util.Comparator.comparing(SplitMonthlyReport.PersonBreakdown::name))
                .toList();
    }

    private List<SplitMonthlyReport.GroupBreakdown> groupBreakdown(
            List<SplitExpenseEntity> monthExpenses,
            Map<UUID, List<SplitParticipantEntity>> participantsByExpense, UUID selfId) {
        Map<UUID, List<SplitExpenseEntity>> byGroup = new LinkedHashMap<>();
        for (SplitExpenseEntity expense : monthExpenses) {
            if (expense.getGroup() != null) {
                byGroup.computeIfAbsent(expense.getGroup().getId(), k -> new ArrayList<>()).add(expense);
            }
        }
        return byGroup.entrySet().stream()
                .map(e -> {
                    List<SplitExpenseEntity> expenses = e.getValue();
                    BigDecimal total = expenses.stream().map(SplitExpenseEntity::getTotalAmount)
                            .reduce(BigDecimal.ZERO, BigDecimal::add);
                    BigDecimal[] mine = expenses.stream()
                            .flatMap(exp -> participantsByExpense.getOrDefault(exp.getId(), List.of())
                                    .stream()
                                    .filter(p -> p.getPerson().getId().equals(selfId)))
                            .reduce(new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO},
                                    (acc, p) -> new BigDecimal[]{
                                            acc[0].add(p.getShareAmount()), acc[1].add(p.getPaidAmount())},
                                    (a, b) -> new BigDecimal[]{a[0].add(b[0]), a[1].add(b[1])});
                    return new SplitMonthlyReport.GroupBreakdown(e.getKey(),
                            expenses.get(0).getGroup().getName(), expenses.size(), total,
                            mine[0], mine[1]);
                })
                .sorted(java.util.Comparator.comparing(SplitMonthlyReport.GroupBreakdown::name))
                .toList();
    }

    private List<SplitMonthlyReport.DebtTrend> debtTrends(
            YearMonth startMonth, YearMonth endMonth,
            List<SplitExpenseEntity> expenses,
            List<SettlementEntity> settlements,
            Map<UUID, List<SplitParticipantEntity>> participantsByExpense,
            UUID selfId) {
        Map<YearMonth, BigDecimal> newDebt = new LinkedHashMap<>();
        Map<YearMonth, BigDecimal> settled = new LinkedHashMap<>();
        for (YearMonth m = startMonth; !m.isAfter(endMonth); m = m.plusMonths(1)) {
            newDebt.put(m, BigDecimal.ZERO);
            settled.put(m, BigDecimal.ZERO);
        }

        for (SplitExpenseEntity expense : expenses) {
            Map<UUID, BigDecimal> nets = new LinkedHashMap<>();
            for (SplitParticipantEntity p : participantsByExpense
                    .getOrDefault(expense.getId(), List.of())) {
                nets.put(p.getPerson().getId(), p.getPaidAmount().subtract(p.getShareAmount()));
            }
            for (SplitAlgorithms.LedgerEntry entry : SplitAlgorithms.greedyPairing(nets)) {
                if (entry.debtorId().equals(selfId)) {
                    newDebt.merge(YearMonth.from(expense.getExpenseDate()), entry.amount(),
                            BigDecimal::add);
                }
            }
        }
        for (SettlementEntity s : settlements) {
            if (s.getFromPerson().getId().equals(selfId)) {
                settled.merge(YearMonth.from(s.getSettlementDate()), s.getAmount(), BigDecimal::add);
            }
        }

        List<SplitMonthlyReport.DebtTrend> trends = new ArrayList<>();
        for (YearMonth m = startMonth; !m.isAfter(endMonth); m = m.plusMonths(1)) {
            trends.add(new SplitMonthlyReport.DebtTrend(m.toString(),
                    newDebt.getOrDefault(m, BigDecimal.ZERO),
                    settled.getOrDefault(m, BigDecimal.ZERO)));
        }
        return trends;
    }

    private List<String> buildInsights(BalancesResponse balances,
                                       List<SplitExpenseEntity> monthExpenses,
                                       List<SettlementEntity> monthSettlements,
                                       YearMonth month, LocalDate asOf, LocalDate today,
                                       Fronted fronted, BigDecimal settlementRate) {
        boolean historical = asOf.isBefore(today);
        List<String> insights = new ArrayList<>();
        if (balances.youOwe().signum() > 0) {
            insights.add((historical ? "As of " + asOf + ", you owed " : "You currently owe ")
                    + balances.youOwe() + " across "
                    + balances.people().stream().filter(p -> p.amount().signum() > 0).count()
                    + " person(s).");
        } else {
            insights.add(historical ? "As of " + asOf + ", you owed nothing." : "You owe nothing right now.");
        }
        if (balances.owedToYou().signum() > 0) {
            insights.add(balances.owedToYou()
                    + (historical ? " was owed to you as of " + asOf + " across " : " is owed to you across ")
                    + balances.people().stream().filter(p -> p.amount().signum() < 0).count()
                    + " person(s).");
        }
        if (!monthExpenses.isEmpty()) {
            insights.add(monthExpenses.size() + " new split expense(s) totalling "
                    + monthExpenses.stream().map(SplitExpenseEntity::getTotalAmount)
                            .reduce(BigDecimal.ZERO, BigDecimal::add)
                    + " were created in " + month + ".");
        }
        if (!monthSettlements.isEmpty()) {
            insights.add(monthSettlements.size() + " settlement(s) recorded in " + month + ".");
        }
        if (settlementRate != null) {
            insights.add((historical ? "Settlement rate as of " + asOf : "Lifetime settlement rate")
                    + ": " + settlementRate + "% of everything you owed.");
        }
        if (fronted.youFronted().signum() > 0) {
            insights.add((historical ? "As of " + asOf + ", you had fronted " : "You are currently fronting ")
                    + fronted.youFronted()
                    + " for others across all splits.");
        }
        return insights;
    }
}

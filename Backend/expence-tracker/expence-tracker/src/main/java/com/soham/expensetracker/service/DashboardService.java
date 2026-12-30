package com.soham.expensetracker.service;

import com.soham.expensetracker.dto.ActualTransactionResponse;
import com.soham.expensetracker.dto.DashboardResponse;
import com.soham.expensetracker.dto.IdealSummaryResponse;
import com.soham.expensetracker.dto.IdealTransactionResponse;
import com.soham.expensetracker.dto.SplitExpenseResponse;
import com.soham.expensetracker.entity.ActualTxnType;
import com.soham.expensetracker.entity.SplitExpenseEntity;
import com.soham.expensetracker.entity.SplitParticipantEntity;
import com.soham.expensetracker.repository.AccountRepository;
import com.soham.expensetracker.repository.ActualTransactionRepository;
import com.soham.expensetracker.repository.IdealTransactionRepository;
import com.soham.expensetracker.repository.PersonRepository;
import com.soham.expensetracker.repository.SplitParticipantRepository;
import com.soham.expensetracker.repository.SplitExpenseRepository;
import com.soham.expensetracker.util.PeriodParser;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Dashboard snapshot (§11, §34): a concise three-system view of one month —
 * explicitly NOT a report. Reuses the domain services so the numbers can
 * never drift from the systems themselves.
 */
@Service
@RequiredArgsConstructor
public class DashboardService {

    private final IdealService idealService;
    private final SplitService splitService;
    private final IdealTransactionRepository idealTransactionRepository;
    private final ActualTransactionRepository actualTransactionRepository;
    private final SplitExpenseRepository splitExpenseRepository;
    private final SplitParticipantRepository splitParticipantRepository;
    private final AccountRepository accountRepository;
    private final PersonRepository personRepository;
    private final UserTimeService userTimeService;

    @Transactional(readOnly = true)
    public DashboardResponse snapshot(UUID userId, String monthStr) {
        YearMonth month = PeriodParser.parseOptionalMonth(monthStr, () -> userTimeService.currentMonthFor(userId));
        String monthLabel = month.toString();

        IdealSummaryResponse ideal = idealService.summary(userId, monthLabel);

        BigDecimal moneyIn = BigDecimal.ZERO;
        BigDecimal moneyOut = BigDecimal.ZERO;
        int actualTxnCount = 0;
        for (var row : actualTransactionRepository.summarizeByTypeBetween(
                userId, month.atDay(1), month.atEndOfMonth())) {
            actualTxnCount += (int) row.getTxnCount();
            if (row.getType() == ActualTxnType.INCOMING) {
                moneyIn = moneyIn.add(row.getTotal());
            } else if (row.getType() == ActualTxnType.OUTGOING) {
                moneyOut = moneyOut.add(row.getTotal());
            }
        }

        var balances = splitService.balances(userId);

        List<IdealTransactionResponse> recentIdeal = idealTransactionRepository
                .findTop5ByUserIdOrderByTxnDateDescCreatedAtDescIdDesc(userId).stream()
                .map(IdealTransactionResponse::from)
                .toList();
        List<ActualTransactionResponse> recentActual = actualTransactionRepository
                .findTop5ByUserIdOrderByTxnDateDescCreatedAtDescIdDesc(userId).stream()
                .map(ActualTransactionResponse::from)
                .toList();
        var recentSplitExpenses = splitExpenseRepository
                .findTop5ByUserIdOrderByExpenseDateDescCreatedAtDescIdDesc(userId);
        List<UUID> recentIds = recentSplitExpenses.stream()
                .map(SplitExpenseEntity::getId)
                .toList();
        Map<UUID, List<SplitParticipantEntity>> participants = recentIds.isEmpty()
                ? Map.of()
                : splitParticipantRepository.findBySplitExpenseIdInOrderByCreatedAtAscIdAsc(recentIds)
                        .stream()
                        .collect(Collectors.groupingBy(p -> p.getSplitExpense().getId()));
        List<SplitExpenseResponse> recentSplits = recentSplitExpenses.stream()
                .map(e -> SplitExpenseResponse.from(e,
                        participants.getOrDefault(e.getId(), List.of())))
                .toList();

        boolean hasNoAccounts = accountRepository
                .findByUserIdAndArchivedFalseOrderByNameAsc(userId).isEmpty();
        boolean hasNoPeople = personRepository
                .findByUserIdAndArchivedFalseOrderByNameAsc(userId).stream()
                .noneMatch(p -> !p.isSelf());

        return new DashboardResponse(
                monthLabel,
                new DashboardResponse.IdealBlock(ideal.monthStarted(), ideal.totalIncoming(),
                        ideal.totalOutgoing(), ideal.budgetRemaining(), ideal.overBudget(),
                        ideal.overBudgetAmount(), ideal.utilizationPercent()),
                new DashboardResponse.ActualBlock(moneyIn, moneyOut,
                        moneyIn.subtract(moneyOut), actualTxnCount),
                new DashboardResponse.SplitsBlock(balances.youOwe(), balances.owedToYou(),
                        balances.netBalance()),
                new DashboardResponse.RecentsBlock(recentIdeal, recentActual, recentSplits),
                new DashboardResponse.HintsBlock(!ideal.monthStarted(), hasNoAccounts, hasNoPeople));
    }
}

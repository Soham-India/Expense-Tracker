package com.soham.expensetracker.report;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * 🤝 Split Monthly Report (§20): relationship-oriented review —
 * obligations, fronted money, settlement activity, groups, trends.
 */
public record SplitMonthlyReport(
        String month,
        LocalDate balanceAsOf,
        BigDecimal moneyYouOwe,
        BigDecimal moneyOwedToYou,
        BigDecimal netBalance,
        BigDecimal moneyYouFronted,
        BigDecimal moneyFrontedForYou,
        NewExpenses newSplitExpenses,
        SettlementActivity settlements,
        List<PersonBreakdown> personBreakdown,
        List<GroupBreakdown> groupBreakdown,
        List<OutstandingPair> outstandingBalances,
        BigDecimal settlementRatePercent,
        PreviousComparison previousMonthComparison,
        List<DebtTrend> debtTrends,
        List<String> keyInsights) {

    public SplitMonthlyReport(String month, BigDecimal moneyYouOwe, BigDecimal moneyOwedToYou,
                              BigDecimal netBalance, BigDecimal moneyYouFronted,
                              BigDecimal moneyFrontedForYou, NewExpenses newSplitExpenses,
                              SettlementActivity settlements, List<PersonBreakdown> personBreakdown,
                              List<GroupBreakdown> groupBreakdown, List<OutstandingPair> outstandingBalances,
                              BigDecimal settlementRatePercent, PreviousComparison previousMonthComparison,
                              List<DebtTrend> debtTrends, List<String> keyInsights) {
        this(month, null, moneyYouOwe, moneyOwedToYou, netBalance, moneyYouFronted,
                moneyFrontedForYou, newSplitExpenses, settlements, personBreakdown,
                groupBreakdown, outstandingBalances, settlementRatePercent,
                previousMonthComparison, debtTrends, keyInsights);
    }

    public record NewExpenses(long count, BigDecimal total) {
    }

    public record SettlementActivity(long count, BigDecimal paidByMe, BigDecimal receivedByMe) {
    }

    /** netWithMe &gt; 0 means they owe you; &lt; 0 means you owe them. */
    public record PersonBreakdown(UUID personId, String name, BigDecimal netWithMe,
                                  long sharedExpenseCount) {
    }

    public record GroupBreakdown(UUID groupId, String name, long expenseCount,
                                 BigDecimal totalAmount, BigDecimal myShare, BigDecimal myPaid) {
    }

    public record OutstandingPair(UUID fromPersonId, String fromPersonName,
                                  UUID toPersonId, String toPersonName, BigDecimal amount) {
    }

    public record PreviousComparison(String previousMonth,
                                     long previousExpenseCount, BigDecimal previousExpenseTotal,
                                     long previousSettlementCount, BigDecimal previousSettlementTotal) {
    }

    public record DebtTrend(String month, BigDecimal newDebtCreated, BigDecimal settledAmount) {
    }
}

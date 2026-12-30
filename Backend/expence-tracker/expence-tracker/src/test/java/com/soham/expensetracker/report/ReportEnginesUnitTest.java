package com.soham.expensetracker.report;

import com.soham.expensetracker.dto.BalancesResponse;
import com.soham.expensetracker.entity.AccountEntity;
import com.soham.expensetracker.entity.AccountType;
import com.soham.expensetracker.entity.ActualTransactionEntity;
import com.soham.expensetracker.entity.ActualTxnType;
import com.soham.expensetracker.entity.IdealMonthEntity;
import com.soham.expensetracker.entity.IdealTransactionEntity;
import com.soham.expensetracker.entity.IdealTxnType;
import com.soham.expensetracker.entity.PaymentMethod;
import com.soham.expensetracker.entity.PersonEntity;
import com.soham.expensetracker.repository.AccountRepository;
import com.soham.expensetracker.repository.ActualTransactionRepository;
import com.soham.expensetracker.repository.IdealMonthRepository;
import com.soham.expensetracker.repository.IdealTransactionRepository;
import com.soham.expensetracker.repository.PersonRepository;
import com.soham.expensetracker.repository.RecurringConfirmationRepository;
import com.soham.expensetracker.repository.SettlementRepository;
import com.soham.expensetracker.repository.SplitExpenseRepository;
import com.soham.expensetracker.repository.SplitParticipantRepository;
import com.soham.expensetracker.service.SplitService;
import com.soham.expensetracker.service.UserTimeService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for SplitReportService, IdealReportService, and ActualReportService
 * covering M3, M7, M11, M12, M13, M15, and M16.
 */
@ExtendWith(MockitoExtension.class)
class ReportEnginesUnitTest {

    private static final UUID USER_ID = UUID.randomUUID();

    @Mock
    private UserTimeService userTimeService;
    @Mock
    private SplitService splitService;
    @Mock
    private PersonRepository personRepository;
    @Mock
    private SplitExpenseRepository splitExpenseRepository;
    @Mock
    private SplitParticipantRepository splitParticipantRepository;
    @Mock
    private SettlementRepository settlementRepository;
    @Mock
    private IdealTransactionRepository idealTxnRepo;
    @Mock
    private IdealMonthRepository idealMonthRepo;
    @Mock
    private RecurringConfirmationRepository confirmationRepo;
    @Mock
    private ActualTransactionRepository actualTxnRepo;
    @Mock
    private AccountRepository accountRepo;

    // ------------------------------------------------------------------ SplitReportService (M3, M11)

    @Test
    void splitReports_flipPersonSignToOwedToYouPositive_andUseHistoricalAsOfDate_M3_M11() {
        SplitReportService service = new SplitReportService(
                splitService, personRepository, splitExpenseRepository,
                splitParticipantRepository, settlementRepository, userTimeService);

        LocalDate today = LocalDate.of(2026, 7, 15);
        when(userTimeService.todayFor(USER_ID)).thenReturn(today);

        UUID selfId = UUID.randomUUID();
        PersonEntity self = new PersonEntity();
        self.setId(selfId);
        self.setName("Me");
        self.setSelf(true);
        when(personRepository.findByUserIdAndSelfTrue(USER_ID)).thenReturn(Optional.of(self));

        UUID aliceId = UUID.randomUUID();
        UUID bobId = UUID.randomUUID();
        // SplitService convention: amount > 0 means user owes them; amount < 0 means they owe user.
        BalancesResponse janBalances = new BalancesResponse(
                new BigDecimal("120.00"),
                new BigDecimal("80.00"),
                new BigDecimal("-40.00"),
                List.of(
                        new BalancesResponse.PersonBalance(aliceId, "Alice", false, new BigDecimal("-80.00")),
                        new BalancesResponse.PersonBalance(bobId, "Bob", false, new BigDecimal("120.00"))),
                List.of());

        when(splitService.balancesAsOf(USER_ID, LocalDate.of(2026, 1, 31))).thenReturn(janBalances);
        when(splitService.balancesAsOf(USER_ID, LocalDate.of(2026, 7, 15))).thenReturn(janBalances);
        when(splitExpenseRepository.findByUserIdAndExpenseDateBetweenOrderByExpenseDateDescIdDesc(
                eq(USER_ID), any(), any())).thenReturn(List.of());
        when(settlementRepository.findByUserIdAndSettlementDateBetweenOrderBySettlementDateDescIdDesc(
                eq(USER_ID), any(), any())).thenReturn(List.of());

        var fronted = mock(SplitParticipantRepository.FrontedTotalsProjection.class);
        when(fronted.getYouFronted()).thenReturn(BigDecimal.ZERO);
        when(fronted.getFrontedForYou()).thenReturn(BigDecimal.ZERO);
        when(splitParticipantRepository.summarizeFrontedTotalsUpTo(USER_ID, selfId, LocalDate.of(2026, 1, 31)))
                .thenReturn(fronted);
        when(settlementRepository.sumAmountPaidByPersonUpTo(USER_ID, selfId, LocalDate.of(2026, 1, 31)))
                .thenReturn(BigDecimal.ZERO);

        SplitMonthlyReport monthly = service.monthly(USER_ID, "2026-01");
        assertThat(monthly.balanceAsOf()).isEqualTo(LocalDate.of(2026, 1, 31));
        assertThat(monthly.personBreakdown())
                .extracting(SplitMonthlyReport.PersonBreakdown::name,
                        SplitMonthlyReport.PersonBreakdown::netWithMe)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("Alice", new BigDecimal("80.00")),
                        org.assertj.core.groups.Tuple.tuple("Bob", new BigDecimal("-120.00")));

        // Current week ends 2026-07-19 (> today 2026-07-15), so balanceAsOf is capped at 2026-07-15
        SplitWeeklyReport weekly = service.weekly(USER_ID, "2026-07-15");
        assertThat(weekly.balanceAsOf()).isEqualTo(LocalDate.of(2026, 7, 15));
        assertThat(weekly.peopleOverview())
                .extracting(SplitWeeklyReport.PersonStanding::name,
                        SplitWeeklyReport.PersonStanding::netWithMe)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("Alice", new BigDecimal("80.00")),
                        org.assertj.core.groups.Tuple.tuple("Bob", new BigDecimal("-120.00")));

        verify(splitService).balancesAsOf(USER_ID, LocalDate.of(2026, 1, 31));
        verify(splitService).balancesAsOf(USER_ID, LocalDate.of(2026, 7, 15));
    }

    // ------------------------------------------------------------------ IdealReportService (M7, M15)

    @Test
    void idealWeekly_anchorsBudgetMonthOnRefDateNotWeekStart_M15() {
        IdealReportService service = new IdealReportService(idealTxnRepo, idealMonthRepo, confirmationRepo, userTimeService);
        LocalDate refDate = LocalDate.of(2026, 7, 1); // Wednesday; week starts 2026-06-29 (June)
        when(idealTxnRepo.findByUserIdAndTxnDateBetweenOrderByTxnDateDescIdDesc(
                USER_ID, LocalDate.of(2026, 6, 29), LocalDate.of(2026, 7, 5)))
                .thenReturn(List.of());

        IdealMonthEntity july = new IdealMonthEntity();
        july.setMonth(LocalDate.of(2026, 7, 1));
        july.setStartingIncoming(new BigDecimal("5000.00"));
        when(idealMonthRepo.findByUserIdAndMonth(USER_ID, LocalDate.of(2026, 7, 1)))
                .thenReturn(Optional.of(july));
        when(idealTxnRepo.sumTotalsByTypeBetween(
                USER_ID, LocalDate.of(2026, 7, 1), LocalDate.of(2026, 7, 31)))
                .thenReturn(List.of());

        IdealWeeklyReport report = service.weekly(USER_ID, "2026-07-01");
        assertThat(report.weekStart()).isEqualTo(LocalDate.of(2026, 6, 29));
        assertThat(report.weekEnd()).isEqualTo(LocalDate.of(2026, 7, 5));
        assertThat(report.budgetMonth()).isEqualTo("2026-07");
        assertThat(report.monthBudgetRemaining()).isEqualByComparingTo("5000.00");

        when(userTimeService.todayFor(USER_ID)).thenReturn(refDate);
        IdealWeeklyReport defaultRefReport = service.weekly(USER_ID, null);
        assertThat(defaultRefReport.budgetMonth()).isEqualTo("2026-07");
    }

    @Test
    void idealMonthly_suppressesEarlyMonthProjectionAndSeparatesFutureEntries_M7() {
        IdealReportService service = new IdealReportService(idealTxnRepo, idealMonthRepo, confirmationRepo, userTimeService);
        IdealMonthEntity july = new IdealMonthEntity();
        july.setMonth(LocalDate.of(2026, 7, 1));
        july.setStartingIncoming(new BigDecimal("4000.00"));
        when(idealMonthRepo.findByUserIdAndMonth(USER_ID, LocalDate.of(2026, 7, 1)))
                .thenReturn(Optional.of(july));
        when(idealMonthRepo.findByUserIdAndMonth(USER_ID, LocalDate.of(2026, 6, 1)))
                .thenReturn(Optional.empty());
        when(idealTxnRepo.sumTotalsByTypeBetween(eq(USER_ID), any(), any())).thenReturn(List.of());

        IdealTransactionEntity earlySpend = idealTxn(IdealTxnType.OUTGOING, "100.00", LocalDate.of(2026, 7, 2));
        IdealTransactionEntity day8Spend = idealTxn(IdealTxnType.OUTGOING, "200.00", LocalDate.of(2026, 7, 8));
        IdealTransactionEntity futureRent = idealTxn(IdealTxnType.OUTGOING, "500.00", LocalDate.of(2026, 7, 25));

        when(idealTxnRepo.findByUserIdAndTxnDateBetweenOrderByTxnDateDescIdDesc(
                USER_ID, LocalDate.of(2026, 7, 1), LocalDate.of(2026, 7, 31)))
                .thenReturn(List.of(earlySpend, day8Spend, futureRent));
        when(idealTxnRepo.findByUserIdAndTxnDateBetweenOrderByTxnDateDescIdDesc(
                USER_ID, LocalDate.of(2026, 2, 1), LocalDate.of(2026, 7, 31)))
                .thenReturn(List.of(earlySpend, day8Spend, futureRent));

        // On day 2 (< 4 elapsed days): projection is suppressed (null)
        when(userTimeService.todayFor(USER_ID)).thenReturn(LocalDate.of(2026, 7, 2));
        IdealMonthlyReport day2Report = service.monthly(USER_ID, "2026-07");
        assertThat(day2Report.projection().projectedMonthEndOutgoing()).isNull();
        assertThat(day2Report.projection().isFullMonthActual()).isFalse();

        // On day 10: to-date = 300.00 -> pace = 30/day * 31 = 930.00 + future 500.00 = 1430.00
        when(userTimeService.todayFor(USER_ID)).thenReturn(LocalDate.of(2026, 7, 10));
        IdealMonthlyReport day10Report = service.monthly(USER_ID, "2026-07");
        assertThat(day10Report.projection().projectedMonthEndOutgoing()).isEqualByComparingTo("1430.00");
        assertThat(day10Report.projection().isFullMonthActual()).isFalse();
        // The current month is compared day for day, without the entry planned for the 25th
        assertThat(day10Report.previousMonthComparison().monthToDate()).isTrue();
        assertThat(day10Report.previousMonthComparison().comparedDays()).isEqualTo(10);
        assertThat(day10Report.previousMonthComparison().outgoingDelta()).isEqualByComparingTo("300.00");

        // An entry posted from a recurring template is counted once: 200 + 100 + 500 = 800
        when(confirmationRepo.findIdealTransactionIdsForMonth(USER_ID, LocalDate.of(2026, 7, 1)))
                .thenReturn(java.util.Set.of(day8Spend.getId()));
        assertThat(service.monthly(USER_ID, "2026-07").projection().projectedMonthEndOutgoing())
                .isEqualByComparingTo("800.00");
    }

    // ------------------------------------------------------------------ ActualReportService (M11, M12, M13, M16)

    @Test
    void actualReports_excludeIncomingFromPaymentMethod_andCompareMtdAndUseHistoricalAsOf_M11_M13_M16() {
        ActualReportService service = new ActualReportService(actualTxnRepo, accountRepo, userTimeService);
        LocalDate today = LocalDate.of(2026, 7, 10);
        when(userTimeService.todayFor(USER_ID)).thenReturn(today);

        AccountEntity bank = new AccountEntity();
        bank.setId(UUID.randomUUID());
        bank.setName("Bank");
        bank.setAccountType(AccountType.BANK);
        bank.setStartingBalance(new BigDecimal("1000.00"));
        when(accountRepo.findByUserIdOrderByNameAsc(USER_ID)).thenReturn(List.of(bank));

        ActualTransactionEntity juneEarlyOut = actualTxn(ActualTxnType.OUTGOING, "100.00",
                LocalDate.of(2026, 6, 5), PaymentMethod.CARD);
        ActualTransactionEntity juneLateOut = actualTxn(ActualTxnType.OUTGOING, "900.00",
                LocalDate.of(2026, 6, 20), PaymentMethod.CARD);
        ActualTransactionEntity julyInUpi = actualTxn(ActualTxnType.INCOMING, "2000.00",
                LocalDate.of(2026, 7, 3), PaymentMethod.UPI);
        ActualTransactionEntity julyOutCard = actualTxn(ActualTxnType.OUTGOING, "250.00",
                LocalDate.of(2026, 7, 6), PaymentMethod.CARD);
        ActualTransactionEntity julyTransfer = actualTxn(ActualTxnType.TRANSFER, "400.00",
                LocalDate.of(2026, 7, 7), PaymentMethod.UPI);
        ActualTransactionEntity julyFutureOut = actualTxn(ActualTxnType.OUTGOING, "500.00",
                LocalDate.of(2026, 7, 25), PaymentMethod.CARD);

        when(actualTxnRepo.findByUserIdAndTxnDateBetweenOrderByTxnDateDescIdDesc(
                USER_ID, LocalDate.of(2026, 2, 1), LocalDate.of(2026, 7, 31)))
                .thenReturn(List.of(juneEarlyOut, juneLateOut, julyInUpi, julyOutCard, julyTransfer, julyFutureOut));

        var julyMovement = mock(ActualTransactionRepository.AccountMovementProjection.class);
        when(julyMovement.getAccountId()).thenReturn(bank.getId());
        when(julyMovement.getTotalInflow()).thenReturn(new BigDecimal("2000.00"));
        when(julyMovement.getTotalOutflow()).thenReturn(new BigDecimal("1250.00"));
        when(actualTxnRepo.summarizeAccountMovements(USER_ID, LocalDate.of(2026, 7, 10)))
                .thenReturn(List.of(julyMovement));

        ActualMonthlyReport julyReport = service.monthly(USER_ID, "2026-07");

        // M11 & M12: balanceAsOf is capped at today (2026-07-10)
        assertThat(julyReport.balanceAsOf()).isEqualTo(LocalDate.of(2026, 7, 10));
        assertThat(julyReport.accountAnalysis()).hasSize(1);
        assertThat(julyReport.accountAnalysis().get(0).currentBalance()).isEqualByComparingTo("1750.00");

        // M16: only OUTGOING transactions appear in paymentMethodAnalysis (CARD, NOT INCOMING UPI)
        assertThat(julyReport.paymentMethodAnalysis())
                .extracting(ActualMonthlyReport.MethodSlice::method,
                        ActualMonthlyReport.MethodSlice::amount)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("CARD", new BigDecimal("750.00")));

        // M13: current month compares July 1..10 against June 1..10 (100.00), excluding June 20 & July 25
        assertThat(julyReport.previousMonthComparison().monthToDate()).isTrue();
        assertThat(julyReport.previousMonthComparison().comparedDays()).isEqualTo(10);
        assertThat(julyReport.previousMonthComparison().previousOut()).isEqualByComparingTo("100.00");
        assertThat(julyReport.previousMonthComparison().outDelta()).isEqualByComparingTo("150.00");

        // Weekly report M16: only OUTGOING
        when(actualTxnRepo.findByUserIdAndTxnDateBetweenOrderByTxnDateDescIdDesc(
                USER_ID, LocalDate.of(2026, 7, 6), LocalDate.of(2026, 7, 12)))
                .thenReturn(List.of(julyInUpi, julyOutCard, julyTransfer));
        ActualWeeklyReport weekly = service.weekly(USER_ID, "2026-07-10");
        assertThat(weekly.paymentMethodBreakdown())
                .extracting(ActualWeeklyReport.MethodSlice::method, ActualWeeklyReport.MethodSlice::amount)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("CARD", new BigDecimal("250.00")));

        // Past month June: full-month comparison & balanceAsOf = 2026-06-30
        when(actualTxnRepo.findByUserIdAndTxnDateBetweenOrderByTxnDateDescIdDesc(
                USER_ID, LocalDate.of(2026, 1, 1), LocalDate.of(2026, 6, 30)))
                .thenReturn(List.of(juneEarlyOut, juneLateOut));
        when(actualTxnRepo.summarizeAccountMovements(USER_ID, LocalDate.of(2026, 6, 30)))
                .thenReturn(List.of());
        ActualMonthlyReport juneReport = service.monthly(USER_ID, "2026-06");
        assertThat(juneReport.balanceAsOf()).isEqualTo(LocalDate.of(2026, 6, 30));
        assertThat(juneReport.previousMonthComparison().monthToDate()).isFalse();
        assertThat(juneReport.previousMonthComparison().outDelta()).isEqualByComparingTo("1000.00");

        verify(actualTxnRepo).summarizeAccountMovements(USER_ID, LocalDate.of(2026, 7, 10));
        verify(actualTxnRepo).summarizeAccountMovements(USER_ID, LocalDate.of(2026, 6, 30));
    }

    private static IdealTransactionEntity idealTxn(IdealTxnType type, String amount, LocalDate date) {
        IdealTransactionEntity t = new IdealTransactionEntity();
        t.setId(UUID.randomUUID());
        t.setType(type);
        t.setAmount(new BigDecimal(amount));
        t.setTxnDate(date);
        t.setDescription("ideal-" + date);
        return t;
    }

    private static ActualTransactionEntity actualTxn(ActualTxnType type, String amount,
                                                   LocalDate date, PaymentMethod method) {
        ActualTransactionEntity t = new ActualTransactionEntity();
        t.setId(UUID.randomUUID());
        t.setType(type);
        t.setAmount(new BigDecimal(amount));
        t.setTxnDate(date);
        t.setPaymentMethod(method);
        t.setDescription("actual-" + date);
        return t;
    }
}

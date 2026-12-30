package com.soham.expensetracker.it;

import com.soham.expensetracker.dto.ActualTransactionRequest;
import com.soham.expensetracker.dto.CreateAccountRequest;
import com.soham.expensetracker.dto.CreateCategoryRequest;
import com.soham.expensetracker.dto.CreateGroupRequest;
import com.soham.expensetracker.dto.CreatePersonRequest;
import com.soham.expensetracker.dto.IdealTransactionRequest;
import com.soham.expensetracker.dto.RegisterRequest;
import com.soham.expensetracker.dto.SettlementRequest;
import com.soham.expensetracker.dto.SplitExpenseRequest;
import com.soham.expensetracker.dto.StartIdealMonthRequest;
import com.soham.expensetracker.entity.AccountType;
import com.soham.expensetracker.entity.ActualTxnType;
import com.soham.expensetracker.entity.CategoryScope;
import com.soham.expensetracker.entity.IdealTxnType;
import com.soham.expensetracker.entity.PaymentMethod;
import com.soham.expensetracker.entity.SplitMethod;
import com.soham.expensetracker.report.ActualReportService;
import com.soham.expensetracker.report.IdealReportService;
import com.soham.expensetracker.report.SplitReportService;
import com.soham.expensetracker.service.ActualService;
import com.soham.expensetracker.service.AuthService;
import com.soham.expensetracker.service.CategoryService;
import com.soham.expensetracker.service.ComparisonService;
import com.soham.expensetracker.service.DashboardService;
import com.soham.expensetracker.service.IdealService;
import com.soham.expensetracker.service.SplitService;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifies E3/E4 SQL query counts via Hibernate Statistics and exercises
 * report engines + dashboard + comparison against real PostgreSQL.
 */
class QueryPerformanceAndReportsIT extends AbstractPostgresIT {

    @Autowired private EntityManagerFactory entityManagerFactory;
    @Autowired private AuthService authService;
    @Autowired private CategoryService categoryService;
    @Autowired private ActualService actualService;
    @Autowired private IdealService idealService;
    @Autowired private SplitService splitService;
    @Autowired private DashboardService dashboardService;
    @Autowired private ComparisonService comparisonService;
    @Autowired private ActualReportService actualReportService;
    @Autowired private IdealReportService idealReportService;
    @Autowired private SplitReportService splitReportService;

    @Test
    void listAccounts_listExpenses_listGroups_andReports_stayBoundedInSqlQueries() {
        var user = authService.register(new RegisterRequest(
                "perf-" + UUID.randomUUID() + "@test.local", "Password123!", "Perf User")).user();
        UUID userId = user.id();

        var cat1 = categoryService.create(userId, new CreateCategoryRequest("Groceries", CategoryScope.BOTH));
        var cat2 = categoryService.create(userId, new CreateCategoryRequest("Utilities", CategoryScope.BOTH));

        // 10 accounts + movements + transfers (previously 21 queries for listAccounts!)
        List<UUID> accountIds = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            accountIds.add(actualService.createAccount(
                    userId, new CreateAccountRequest("Bank-" + i, AccountType.BANK, new BigDecimal("1000.00"))).id());
        }
        for (int i = 0; i < 10; i++) {
            actualService.addTransaction(userId, new ActualTransactionRequest(
                    ActualTxnType.INCOMING, new BigDecimal("200.00"),
                    i % 2 == 0 ? cat1.id() : cat2.id(), null,
                    accountIds.get(i), null, PaymentMethod.UPI,
                    "Inflow " + i, LocalDate.of(2026, 8, (i % 20) + 1), null));
            actualService.addTransaction(userId, new ActualTransactionRequest(
                    ActualTxnType.OUTGOING, new BigDecimal("50.00"),
                    i % 2 == 0 ? cat1.id() : cat2.id(), null,
                    accountIds.get(i), null, PaymentMethod.CARD,
                    "Outflow " + i, LocalDate.of(2026, 8, (i % 20) + 1), null));
        }
        actualService.addTransaction(userId, new ActualTransactionRequest(
                ActualTxnType.TRANSFER, new BigDecimal("100.00"),
                null, null, accountIds.get(0), accountIds.get(1),
                null, "Transfer 0->1", LocalDate.of(2026, 8, 15), null));

        // Ideal setup
        idealService.startMonth(userId, new StartIdealMonthRequest("2026-08", new BigDecimal("5000.00")));
        idealService.addTransaction(userId, new IdealTransactionRequest(
                IdealTxnType.OUTGOING, new BigDecimal("1200.00"),
                cat1.id(), null, "Planned Food", LocalDate.of(2026, 8, 10), null));

        // Splits: 5 groups + 12 historical expenses across earlier & target months
        var people = splitService.listPeople(userId, false);
        UUID selfId = people.stream().filter(p -> p.self()).findFirst().orElseThrow().id();
        UUID aliceId = splitService.createPerson(userId, new CreatePersonRequest("Alice", null)).id();
        UUID bobId = splitService.createPerson(userId, new CreatePersonRequest("Bob", null)).id();

        UUID groupId = null;
        for (int g = 0; g < 5; g++) {
            var grp = splitService.createGroup(userId, new CreateGroupRequest(
                    "Group-" + g, "Trip", List.of(selfId, aliceId, bobId)));
            if (g == 0) {
                groupId = grp.id();
            }
        }
        for (int i = 0; i < 8; i++) {
            LocalDate date = i < 4 ? LocalDate.of(2026, 3, i + 1) : LocalDate.of(2026, 8, i + 1);
            splitService.createExpense(userId, new SplitExpenseRequest(
                    groupId, selfId, "Dinner-" + i, new BigDecimal("300.00"), SplitMethod.EQUAL, date,
                    List.of(
                            new SplitExpenseRequest.ParticipantInput(selfId, new BigDecimal("300.00"), null),
                            new SplitExpenseRequest.ParticipantInput(aliceId, BigDecimal.ZERO, null),
                            new SplitExpenseRequest.ParticipantInput(bobId, BigDecimal.ZERO, null))));
        }
        splitService.createSettlement(userId, new SettlementRequest(
                aliceId, selfId, new BigDecimal("100.00"), LocalDate.of(2026, 8, 18), "Partial", null));

        Statistics stats = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        stats.setStatisticsEnabled(true);

        // E4: 10 accounts must run in constant <= 3 SQL queries (accounts + time zone for "today" + grouped movements)
        stats.clear();
        var accountsResp = actualService.listAccounts(userId, true);
        assertThat(accountsResp.accounts()).hasSize(10);
        assertThat(accountsResp.accounts().get(0).currentBalance()).isEqualByComparingTo("1050.00");
        assertThat(accountsResp.accounts().get(1).currentBalance()).isEqualByComparingTo("1250.00");
        assertThat(stats.getPrepareStatementCount()).isLessThanOrEqualTo(3);

        // E4: Actual transaction list uses EntityGraph (no category/account N+1)
        stats.clear();
        var actualList = actualService.listTransactions(userId, "2026-08", null, null);
        assertThat(actualList).hasSize(21);
        assertThat(stats.getPrepareStatementCount()).isLessThanOrEqualTo(2);

        // E4: 5 groups with 3 members each run in constant <= 2 SQL queries
        stats.clear();
        var groups = splitService.listGroups(userId);
        assertThat(groups).hasSize(5);
        assertThat(groups.get(0).members()).hasSize(3);
        assertThat(stats.getPrepareStatementCount()).isLessThanOrEqualTo(2);

        // E3: Month split expenses query loads only August expenses & participants (<= 3 queries)
        stats.clear();
        var augExpenses = splitService.listExpenses(userId, "2026-08", null);
        assertThat(augExpenses).hasSize(4);
        assertThat(stats.getPrepareStatementCount()).isLessThanOrEqualTo(2);

        // Report engines, dashboard, and comparison work end-to-end against Postgres with bounded queries
        stats.clear();
        var actualMonthly = actualReportService.monthly(userId, "2026-08");
        assertThat(actualMonthly.cashFlowOverview().moneyIn()).isEqualByComparingTo("2000.00");
        assertThat(actualMonthly.cashFlowOverview().moneyOut()).isEqualByComparingTo("500.00");
        assertThat(actualMonthly.accountAnalysis()).hasSize(10);
        assertThat(stats.getPrepareStatementCount()).isLessThanOrEqualTo(4);

        var idealMonthly = idealReportService.monthly(userId, "2026-08");
        assertThat(idealMonthly.overview().totalOutgoing()).isEqualByComparingTo("1200.00");

        stats.clear();
        var splitMonthly = splitReportService.monthly(userId, "2026-08");
        assertThat(splitMonthly.newSplitExpenses().count()).isEqualTo(4);
        assertThat(splitMonthly.settlements().receivedByMe()).isEqualByComparingTo("100.00");
        assertThat(splitMonthly.moneyYouFronted()).isEqualByComparingTo("1600.00");
        assertThat(stats.getPrepareStatementCount()).isLessThanOrEqualTo(12);

        var snapshot = dashboardService.snapshot(userId, "2026-08");
        assertThat(snapshot.actual().txnCount()).isEqualTo(21);
        var cmp = comparisonService.compare(userId, "2026-08");
        assertThat(cmp.rows()).hasSize(2);
    }
}

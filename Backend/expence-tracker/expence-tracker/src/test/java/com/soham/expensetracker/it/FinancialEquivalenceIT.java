package com.soham.expensetracker.it;

import com.soham.expensetracker.dto.AccountResponse;
import com.soham.expensetracker.dto.BalancesResponse;
import com.soham.expensetracker.dto.RegisterRequest;
import com.soham.expensetracker.report.SplitReportService;
import com.soham.expensetracker.repository.SplitParticipantRepository;
import com.soham.expensetracker.service.ActualService;
import com.soham.expensetracker.service.AuthService;
import com.soham.expensetracker.service.SplitAlgorithms;
import com.soham.expensetracker.service.SplitService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The SQL aggregates (E3, E4) must give exactly the figures the original
 * row-by-row Java produced, on random data that includes several payers and
 * expenses paid too little or too much.
 */
class FinancialEquivalenceIT extends AbstractPostgresIT {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private AuthService authService;
    @Autowired private SplitService splitService;
    @Autowired private ActualService actualService;
    @Autowired private SplitReportService splitReports;
    @Autowired private SplitParticipantRepository participants;

    @Test
    void balancesAndFrontedTotals_matchTheOriginalAlgorithm() {
        for (long seed = 1; seed <= 5; seed++) {
            Random random = new Random(seed);
            UUID user = register();
            UUID self = jdbc.queryForObject("select id from people where user_id = ? and is_self", UUID.class, user);
            List<UUID> people = new ArrayList<>(List.of(self));
            for (int i = 0; i < 4; i++) {
                people.add(jdbc.queryForObject("insert into people (user_id, name) values (?, ?) returning id",
                        UUID.class, user, "P" + i));
            }

            Map<List<UUID>, BigDecimal> owed = new HashMap<>();
            BigDecimal fronted = BigDecimal.ZERO;
            BigDecimal frontedForMe = BigDecimal.ZERO;
            BigDecimal frontedUpToJan = BigDecimal.ZERO;
            BigDecimal frontedForMeUpToJan = BigDecimal.ZERO;
            LocalDate janCutoff = LocalDate.of(2026, 1, 31);
            for (int e = 0; e < 150; e++) {
                Collections.shuffle(people, random);
                List<UUID> party = people.subList(0, 1 + random.nextInt(5));
                int[] share = new int[party.size()];
                int[] paid = new int[party.size()];
                int total = 0;
                for (int i = 0; i < share.length; i++) {
                    share[i] = random.nextInt(9000);
                    total += share[i];
                }
                paid[0] = total;
                switch (random.nextInt(5)) {
                    case 0 -> paid[0] = random.nextInt(total + 2);
                    case 1 -> paid[0] = total + random.nextInt(5000);
                    case 2 -> {
                        paid[0] = total / 3;
                        paid[paid.length - 1] += total - total / 3;
                    }
                    default -> { }
                }
                LocalDate expDate = LocalDate.of(2024, 1, 1).plusDays(random.nextInt(900));
                UUID expense = jdbc.queryForObject("""
                        insert into split_expenses (user_id, created_by, total_amount, split_method, expense_date)
                        values (?, ?, 1, 'EXACT', ?) returning id""", UUID.class, user, self,
                        expDate);
                Map<UUID, BigDecimal> nets = new HashMap<>();
                for (int i = 0; i < share.length; i++) {
                    BigDecimal s = BigDecimal.valueOf(share[i], 2);
                    BigDecimal p = BigDecimal.valueOf(paid[i], 2);
                    jdbc.update("""
                            insert into split_participants (user_id, split_expense_id, person_id, share_amount, paid_amount)
                            values (?, ?, ?, ?, ?)""", user, expense, party.get(i), s, p);
                    nets.put(party.get(i), p.subtract(s));
                    if (party.get(i).equals(self)) {
                        BigDecimal deltaFronted = p.subtract(s).max(BigDecimal.ZERO);
                        BigDecimal deltaFrontedForMe = s.subtract(p).max(BigDecimal.ZERO);
                        fronted = fronted.add(deltaFronted);
                        frontedForMe = frontedForMe.add(deltaFrontedForMe);
                        if (!expDate.isAfter(janCutoff)) {
                            frontedUpToJan = frontedUpToJan.add(deltaFronted);
                            frontedForMeUpToJan = frontedForMeUpToJan.add(deltaFrontedForMe);
                        }
                    }
                }
                for (var entry : SplitAlgorithms.greedyPairing(nets)) {
                    owed.merge(List.of(entry.debtorId(), entry.creditorId()), entry.amount(), BigDecimal::add);
                }
            }
            for (int i = 0; i < 20; i++) {
                Collections.shuffle(people, random);
                BigDecimal amount = BigDecimal.valueOf(1 + random.nextInt(9000), 2);
                jdbc.update("""
                        insert into settlements (user_id, from_person_id, to_person_id, amount, settlement_date)
                        values (?, ?, ?, ?, '2026-01-01')""", user, people.get(0), people.get(1), amount);
                owed.merge(List.of(people.get(0), people.get(1)), amount.negate(), BigDecimal::add);
            }

            BalancesResponse actual = splitService.balances(user);
            Map<List<UUID>, BigDecimal> reported = new HashMap<>();
            actual.pairs().forEach(p -> reported.put(List.of(p.fromPersonId(), p.toPersonId()), p.amount()));
            for (UUID a : people) {
                for (UUID b : people) {
                    BigDecimal net = owed.getOrDefault(List.of(a, b), BigDecimal.ZERO)
                            .subtract(owed.getOrDefault(List.of(b, a), BigDecimal.ZERO));
                    BigDecimal shown = reported.get(List.of(a, b));
                    if (net.signum() > 0) {
                        assertThat(shown).as("seed %d", seed).isEqualByComparingTo(net);
                    } else {
                        assertThat(shown).as("seed %d", seed).isNull();
                    }
                }
            }
            var janReport = splitReports.monthly(user, "2026-01");
            assertThat(janReport.balanceAsOf()).isEqualTo(janCutoff);
            assertThat(janReport.moneyYouFronted()).isEqualByComparingTo(frontedUpToJan);
            assertThat(janReport.moneyFrontedForYou()).isEqualByComparingTo(frontedForMeUpToJan);

            var fullReport = splitReports.monthly(user, "2026-07");
            assertThat(fullReport.moneyYouFronted()).isEqualByComparingTo(fronted);
            assertThat(fullReport.moneyFrontedForYou()).isEqualByComparingTo(frontedForMe);
        }
    }

    @Test
    void ordinaryHistory_isSummedInTheDatabase_notLoaded() {
        UUID user = register();
        UUID self = jdbc.queryForObject("select id from people where user_id = ? and is_self", UUID.class, user);
        UUID ann = jdbc.queryForObject("insert into people (user_id, name) values (?, 'Ann') returning id",
                UUID.class, user);
        for (int i = 0; i < 50; i++) {
            UUID expense = jdbc.queryForObject("""
                    insert into split_expenses (user_id, created_by, total_amount, split_method, expense_date)
                    values (?, ?, 10, 'EQUAL', '2026-01-01') returning id""", UUID.class, user, self);
            jdbc.update("""
                    insert into split_participants (user_id, split_expense_id, person_id, share_amount, paid_amount)
                    values (?, ?, ?, 5, 10), (?, ?, ?, 5, 0)""", user, expense, self, user, expense, ann);
        }
        assertThat(participants.findNetsNeedingPairingUpTo(user, LocalDate.of(2026, 12, 31))).isEmpty();
        assertThat(participants.sumSinglePayerDebtsUpTo(user, LocalDate.of(2026, 12, 31))).hasSize(1);
        assertThat(splitService.balances(user).owedToYou()).isEqualByComparingTo("250");
    }

    @Test
    void accountBalances_matchAWalkOverEveryTransaction() {
        Random random = new Random(7);
        UUID user = register();
        List<UUID> accounts = new ArrayList<>();
        Map<UUID, BigDecimal> expected = new HashMap<>();
        for (int i = 0; i < 4; i++) {
            UUID id = jdbc.queryForObject("""
                    insert into accounts (user_id, name, account_type, starting_balance)
                    values (?, ?, 'BANK', 100) returning id""", UUID.class, user, "A" + i);
            accounts.add(id);
            expected.put(id, new BigDecimal("100"));
        }
        for (int i = 0; i < 300; i++) {
            Collections.shuffle(accounts, random);
            BigDecimal amount = BigDecimal.valueOf(1 + random.nextInt(99999), 2);
            String type = List.of("INCOMING", "OUTGOING", "TRANSFER").get(random.nextInt(3));
            UUID from = random.nextInt(6) == 0 && !type.equals("TRANSFER") ? null : accounts.get(0);
            UUID to = type.equals("TRANSFER") ? accounts.get(1) : null;
            jdbc.update("""
                    insert into actual_transactions (user_id, type, amount, account_id, transfer_to_account_id, txn_date)
                    values (?, ?::actual_txn_type, ?, ?, ?, '2026-01-01')""", user, type, amount, from, to);
            if (from != null) {
                expected.merge(from, type.equals("INCOMING") ? amount : amount.negate(), BigDecimal::add);
            }
            if (to != null) {
                expected.merge(to, amount, BigDecimal::add);
            }
        }
        for (AccountResponse account : actualService.listAccounts(user, true).accounts()) {
            assertThat(account.currentBalance()).isEqualByComparingTo(expected.get(account.id()));
        }
    }

    private UUID register() {
        return authService.register(new RegisterRequest(
                "eq-" + UUID.randomUUID() + "@test.local", "Password123!", "Equivalence")).user().id();
    }
}

package com.soham.expensetracker.it;

import com.soham.expensetracker.dto.ActualTransactionRequest;
import com.soham.expensetracker.dto.CreateAccountRequest;
import com.soham.expensetracker.dto.CreateCategoryRequest;
import com.soham.expensetracker.dto.CreateSubcategoryRequest;
import com.soham.expensetracker.dto.RegisterRequest;
import com.soham.expensetracker.entity.AccountType;
import com.soham.expensetracker.entity.ActualTxnType;
import com.soham.expensetracker.entity.CategoryScope;
import com.soham.expensetracker.service.ActualService;
import com.soham.expensetracker.service.AuthService;
import com.soham.expensetracker.service.CategoryService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Verifies Flyway migrations V1-V5, E7 DB-level composite ownership FKs,
 * E10 index additions/duplicate removals, and E12 dead-view removal against
 * a real PostgreSQL instance.
 */
class SchemaAndOwnershipIT extends AbstractPostgresIT {

    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private AuthService authService;
    @Autowired private ActualService actualService;
    @Autowired private CategoryService categoryService;

    @Test
    void flywayAppliedAllMigrations_cleanedDuplicateIndexes_andAddedForeignKeyIndexes() {
        List<String> versions = jdbcTemplate.queryForList(
                "SELECT version FROM flyway_schema_history WHERE success = true ORDER BY installed_rank",
                String.class);
        assertThat(versions).containsExactly("1", "2", "3", "4", "5", "6", "7");

        Integer deadViewCount = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM information_schema.views WHERE table_schema = 'public' AND table_name = 'v_settlement_ledger'",
                Integer.class);
        assertThat(deadViewCount).isZero();

        List<String> indexes = jdbcTemplate.queryForList(
                "SELECT indexname FROM pg_indexes WHERE schemaname = 'public'",
                String.class);

        // E10: 5 duplicate indexes removed
        assertThat(indexes).doesNotContain(
                "idx_categories_user",
                "idx_subcategories_category",
                "idx_ideal_months_user",
                "idx_accounts_user",
                "idx_split_participants_expense");

        // E10 + V6: missing FK & hot lookup indexes created
        assertThat(indexes).contains(
                "idx_ideal_txn_subcategory",
                "idx_actual_txn_subcategory",
                "idx_actual_txn_transfer_to_account",
                "idx_split_expenses_created_by",
                "idx_split_participants_user_person",
                "idx_settlements_actual_transaction",
                "idx_recurring_entries_category",
                "idx_recurring_entries_subcategory",
                "idx_recurring_entries_account",
                "idx_recurring_conf_user_month",
                "idx_recurring_conf_ideal_txn",
                "idx_recurring_conf_actual_txn",
                "uq_recurring_confirmations_template_month",
                "uq_recurring_entries_user_id",
                "uq_ideal_transactions_user_id");

        List<String> userColumns = jdbcTemplate.queryForList(
                "SELECT column_name FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'users'",
                String.class);
        assertThat(userColumns).contains("timezone");

        List<String> settlementColumns = jdbcTemplate.queryForList(
                "SELECT column_name FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'settlements'",
                String.class);
        assertThat(settlementColumns).contains("version", "updated_at");
    }

    @Test
    void compositeForeignKeys_blockCrossUserAndCrossCategoryAssociationsAtDbLevel() {
        var userA = authService.register(new RegisterRequest(
                "owner-a-" + UUID.randomUUID() + "@test.local", "Password123!", "Owner A")).user();
        var userB = authService.register(new RegisterRequest(
                "owner-b-" + UUID.randomUUID() + "@test.local", "Password123!", "Owner B")).user();

        var accountA = actualService.createAccount(
                userA.id(), new CreateAccountRequest("A Bank", AccountType.BANK, BigDecimal.ZERO));
        var catA = categoryService.create(userA.id(), new CreateCategoryRequest("A Cat", CategoryScope.BOTH));
        var catB = categoryService.create(userB.id(), new CreateCategoryRequest("B Cat", CategoryScope.BOTH));
        var subB = categoryService.addSubcategory(userB.id(), catB.id(), new CreateSubcategoryRequest("B Sub"));

        // User B trying to attach an Actual transaction directly to User A's account must be rejected by Postgres FK
        assertThatThrownBy(() -> jdbcTemplate.update("""
                        INSERT INTO actual_transactions (id, user_id, type, amount, account_id, txn_date)
                        VALUES (?, ?, 'OUTGOING'::actual_txn_type, 100.00, ?, CURRENT_DATE)
                        """,
                UUID.randomUUID(), userB.id(), accountA.id()))
                .isInstanceOf(DataIntegrityViolationException.class);

        // User B trying to attach User A's category must fail DB composite FK
        assertThatThrownBy(() -> jdbcTemplate.update("""
                        INSERT INTO actual_transactions (id, user_id, type, amount, category_id, txn_date)
                        VALUES (?, ?, 'OUTGOING'::actual_txn_type, 100.00, ?, CURRENT_DATE)
                        """,
                UUID.randomUUID(), userB.id(), catA.id()))
                .isInstanceOf(DataIntegrityViolationException.class);

        // Mismatched (category_id, subcategory_id) across different categories must fail DB composite FK
        var otherCatB = categoryService.create(userB.id(), new CreateCategoryRequest("B Other", CategoryScope.BOTH));
        assertThatThrownBy(() -> jdbcTemplate.update("""
                        INSERT INTO actual_transactions (id, user_id, type, amount, category_id, subcategory_id, txn_date)
                        VALUES (?, ?, 'OUTGOING'::actual_txn_type, 50.00, ?, ?, CURRENT_DATE)
                        """,
                UUID.randomUUID(), userB.id(), otherCatB.id(), subB.id()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void deletingLinkedActualTransaction_setsSettlementLinkToNullWithoutViolatingUserOwnershipFk() {
        var user = authService.register(new RegisterRequest(
                "settle-link-" + UUID.randomUUID() + "@test.local", "Password123!", "Settle User")).user();
        var acct = actualService.createAccount(
                user.id(), new CreateAccountRequest("Wallet", AccountType.CASH, BigDecimal.TEN));
        var txn = actualService.addTransaction(user.id(), new ActualTransactionRequest(
                ActualTxnType.OUTGOING, new BigDecimal("250.00"),
                null, null, acct.id(), null, null, "Pay Bob", LocalDate.of(2026, 8, 12), null));

        UUID selfPersonId = jdbcTemplate.queryForObject(
                "SELECT id FROM people WHERE user_id = ? AND is_self = true", UUID.class, user.id());
        UUID bobPersonId = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO people (id, user_id, name, is_self) VALUES (?, ?, 'Bob', false)",
                bobPersonId, user.id());
        UUID settlementId = UUID.randomUUID();
        jdbcTemplate.update("""
                        INSERT INTO settlements (id, user_id, from_person_id, to_person_id, amount, settlement_date, actual_transaction_id)
                        VALUES (?, ?, ?, ?, 250.00, '2026-08-12', ?)
                        """,
                settlementId, user.id(), selfPersonId, bobPersonId, txn.id());

        actualService.deleteTransaction(user.id(), txn.id());

        UUID remainingLink = jdbcTemplate.queryForObject(
                "SELECT actual_transaction_id FROM settlements WHERE id = ?", UUID.class, settlementId);
        UUID ownerPreserved = jdbcTemplate.queryForObject(
                "SELECT user_id FROM settlements WHERE id = ?", UUID.class, settlementId);
        assertThat(remainingLink).isNull();
        assertThat(ownerPreserved).isEqualTo(user.id());
    }
}

package com.soham.expensetracker.service;

import com.soham.expensetracker.dto.AccountResponse;
import com.soham.expensetracker.dto.AccountsResponse;
import com.soham.expensetracker.dto.ActualTransactionRequest;
import com.soham.expensetracker.dto.CreateAccountRequest;
import com.soham.expensetracker.entity.AccountEntity;
import com.soham.expensetracker.entity.AccountType;
import com.soham.expensetracker.entity.ActualTransactionEntity;
import com.soham.expensetracker.entity.ActualTxnType;
import com.soham.expensetracker.entity.CategoryEntity;
import com.soham.expensetracker.entity.CategoryScope;
import com.soham.expensetracker.entity.RecurringConfirmationEntity;
import com.soham.expensetracker.entity.RecurringEntryEntity;
import com.soham.expensetracker.exception.DuplicateResourceException;
import com.soham.expensetracker.exception.InvalidRequestException;
import com.soham.expensetracker.exception.ResourceInUseException;
import com.soham.expensetracker.repository.AccountRepository;
import com.soham.expensetracker.repository.ActualTransactionRepository;
import com.soham.expensetracker.repository.CategoryRepository;
import com.soham.expensetracker.repository.RecurringConfirmationRepository;
import com.soham.expensetracker.repository.SubcategoryRepository;
import com.soham.expensetracker.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ActualServiceTest {

    private static final UUID USER_ID = UUID.randomUUID();

    @Mock
    private AccountRepository accountRepository;
    @Mock
    private ActualTransactionRepository actualTransactionRepository;
    @Mock
    private CategoryRepository categoryRepository;
    @Mock
    private SubcategoryRepository subcategoryRepository;
    @Mock
    private RecurringConfirmationRepository recurringConfirmationRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private UserTimeService userTimeService;

    @InjectMocks
    private ActualService actualService;

    @Test
    void createAccount_duplicateName_throwsConflict() {
        when(accountRepository.existsByUserIdAndNameIgnoreCase(USER_ID, "sbi")).thenReturn(true);

        assertThatThrownBy(() ->
                actualService.createAccount(USER_ID, new CreateAccountRequest("sbi", AccountType.BANK, null)))
                .isInstanceOf(DuplicateResourceException.class);
    }

    @Test
    void addTransfer_missingTargetAccount_rejected() {
        assertThatThrownBy(() -> actualService.addTransaction(USER_ID,
                transferRequest("1000", UUID.randomUUID(), null)))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("source and a target");
    }

    @Test
    void addTransfer_sameAccountOnBothSides_rejected() {
        UUID same = UUID.randomUUID();

        assertThatThrownBy(() -> actualService.addTransaction(USER_ID,
                transferRequest("1000", same, same)))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("must be different");
    }

    @Test
    void addTransfer_withCategory_rejectedAsNotIncomeOrExpense() {
        assertThatThrownBy(() -> {
            ActualTransactionRequest request = new ActualTransactionRequest(
                    ActualTxnType.TRANSFER, new BigDecimal("1000"),
                    UUID.randomUUID(), null, UUID.randomUUID(), UUID.randomUUID(),
                    null, null, LocalDate.of(2026, 8, 10), null);
            actualService.addTransaction(USER_ID, request);
        }).isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("not income or expense");
    }

    @Test
    void addTransfer_happyPath_resolvesBothAccounts() {
        UUID fromId = UUID.randomUUID();
        UUID toId = UUID.randomUUID();
        stubOwnedAccount(fromId);
        stubOwnedAccount(toId);
        when(actualTransactionRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        var response = actualService.addTransaction(
                USER_ID, transferRequest("5000", fromId, toId));

        ArgumentCaptor<com.soham.expensetracker.entity.ActualTransactionEntity> captor =
                ArgumentCaptor.forClass(com.soham.expensetracker.entity.ActualTransactionEntity.class);
        verify(actualTransactionRepository).save(captor.capture());
        assertThat(captor.getValue().getAccount().getId()).isEqualTo(fromId);
        assertThat(captor.getValue().getTransferToAccount().getId()).isEqualTo(toId);
        assertThat(response.type()).isEqualTo(ActualTxnType.TRANSFER);
    }

    @Test
    void addNonTransfer_withTransferTarget_rejected() {
        assertThatThrownBy(() -> {
            ActualTransactionRequest request = new ActualTransactionRequest(
                    ActualTxnType.INCOMING, new BigDecimal("500"), null, null,
                    UUID.randomUUID(), UUID.randomUUID(), null, null,
                    LocalDate.of(2026, 8, 10), null);
            actualService.addTransaction(USER_ID, request);
        }).isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("only valid for TRANSFER");
    }

    @Test
    void addExpense_idealOnlyCategory_rejected() {
        CategoryEntity idealOnly = new CategoryEntity();
        idealOnly.setId(UUID.randomUUID());
        idealOnly.setName("Planned Vacation");
        idealOnly.setScope(CategoryScope.IDEAL);
        when(categoryRepository.findByUserIdAndId(USER_ID, idealOnly.getId()))
                .thenReturn(Optional.of(idealOnly));

        assertThatThrownBy(() -> {
            ActualTransactionRequest request = new ActualTransactionRequest(
                    ActualTxnType.OUTGOING, new BigDecimal("900"),
                    idealOnly.getId(), null, null, null, null, null,
                    LocalDate.of(2026, 8, 12), null);
            actualService.addTransaction(USER_ID, request);
        }).isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("not available in the Actual system");
    }

    @Test
    void listAccounts_balanceMath_includesTransfers_andFlagsPartialData_andSeparatesFutureProjection() {
        AccountEntity sbi = account("SBI", new BigDecimal("5000"));
        AccountEntity upi = account("UPI Wallet", null);
        LocalDate today = LocalDate.of(2026, 8, 20);
        when(userTimeService.todayFor(USER_ID)).thenReturn(today);
        when(accountRepository.findByUserIdOrderByNameAsc(USER_ID)).thenReturn(List.of(sbi, upi));
        var sbiMovement = mock(ActualTransactionRepository.AccountMovementProjection.class);
        when(sbiMovement.getAccountId()).thenReturn(sbi.getId());
        when(sbiMovement.getTotalInflow()).thenReturn(new BigDecimal("3000"));
        when(sbiMovement.getTotalOutflow()).thenReturn(new BigDecimal("4500"));
        when(sbiMovement.getProjectedInflow()).thenReturn(new BigDecimal("3000"));
        when(sbiMovement.getProjectedOutflow()).thenReturn(new BigDecimal("5500"));
        when(actualTransactionRepository.summarizeAccountMovements(USER_ID, today)).thenReturn(List.of(sbiMovement));

        AccountsResponse response = actualService.listAccounts(USER_ID, true);

        assertThat(response.allStartingBalancesConfigured()).isFalse();
        AccountResponse sbiResponse = response.accounts().get(0);
        assertThat(sbiResponse.currentBalance()).isEqualByComparingTo("3500");
        assertThat(sbiResponse.projectedBalance()).isEqualByComparingTo("2500");
        assertThat(response.accounts().get(1).currentBalance()).isNull();
        assertThat(response.accounts().get(1).projectedBalance()).isNull();
    }

    @Test
    void listTransactions_accountFilter_matchesIncomingTransfers_andRespectsTypeFilter() {
        UUID savingsId = UUID.randomUUID();
        stubOwnedAccount(savingsId);
        when(actualTransactionRepository.findByAccountInvolvementAndDateBetween(
                USER_ID, savingsId, LocalDate.of(2026, 8, 1), LocalDate.of(2026, 8, 31)))
                .thenReturn(List.of());
        when(actualTransactionRepository.findByAccountInvolvementAndTypeAndDateBetween(
                USER_ID, savingsId, ActualTxnType.TRANSFER, LocalDate.of(2026, 8, 1), LocalDate.of(2026, 8, 31)))
                .thenReturn(List.of());

        actualService.listTransactions(USER_ID, "2026-08", null, savingsId);
        actualService.listTransactions(USER_ID, "2026-08", ActualTxnType.TRANSFER, savingsId);

        verify(actualTransactionRepository).findByAccountInvolvementAndDateBetween(
                USER_ID, savingsId, LocalDate.of(2026, 8, 1), LocalDate.of(2026, 8, 31));
        verify(actualTransactionRepository).findByAccountInvolvementAndTypeAndDateBetween(
                USER_ID, savingsId, ActualTxnType.TRANSFER, LocalDate.of(2026, 8, 1), LocalDate.of(2026, 8, 31));
    }

    @Test
    void deleteTransaction_reopensLinkedRecurringConfirmation_andRecomputesLatestMonth() {
        UUID txnId = UUID.randomUUID();
        ActualTransactionEntity txn = new ActualTransactionEntity();
        txn.setId(txnId);
        RecurringEntryEntity template = new RecurringEntryEntity();
        template.setId(UUID.randomUUID());
        template.setLastConfirmedMonth(LocalDate.of(2026, 8, 1));
        RecurringConfirmationEntity confirmation = new RecurringConfirmationEntity();
        confirmation.setRecurringEntry(template);
        confirmation.setConfirmedMonth(LocalDate.of(2026, 8, 1));

        when(actualTransactionRepository.findByUserIdAndId(USER_ID, txnId)).thenReturn(Optional.of(txn));
        when(recurringConfirmationRepository.findByActualTransactionId(txnId)).thenReturn(Optional.of(confirmation));
        when(recurringConfirmationRepository.findLatestConfirmedMonth(template.getId()))
                .thenReturn(Optional.of(LocalDate.of(2026, 7, 1)));

        actualService.deleteTransaction(USER_ID, txnId);

        verify(recurringConfirmationRepository).delete(confirmation);
        verify(recurringConfirmationRepository).flush();
        verify(actualTransactionRepository).delete(txn);
        assertThat(template.getLastConfirmedMonth()).isEqualTo(LocalDate.of(2026, 7, 1));
    }

    @Test
    void deleteAccount_referencedByTransactions_translatesToConflict() {
        AccountEntity sbi = account("SBI", BigDecimal.TEN);
        when(accountRepository.findByUserIdAndId(USER_ID, sbi.getId())).thenReturn(Optional.of(sbi));
        doThrow(new DataIntegrityViolationException("fk"))
                .when(accountRepository).delete(sbi);

        assertThatThrownBy(() -> actualService.deleteAccount(USER_ID, sbi.getId()))
                .isInstanceOf(ResourceInUseException.class)
                .hasMessageContaining("archive it instead");
    }

    private ActualTransactionRequest transferRequest(String amount, UUID from, UUID to) {
        return new ActualTransactionRequest(
                ActualTxnType.TRANSFER, new BigDecimal(amount), null, null,
                from, to, null, null, LocalDate.of(2026, 8, 10), null);
    }

    private void stubOwnedAccount(UUID accountId) {
        AccountEntity account = new AccountEntity();
        account.setId(accountId);
        account.setName("Acc-" + accountId);
        when(accountRepository.findByUserIdAndId(USER_ID, accountId)).thenReturn(Optional.of(account));
    }

    private AccountEntity account(String name, BigDecimal startingBalance) {
        AccountEntity entity = new AccountEntity();
        entity.setId(UUID.randomUUID());
        entity.setName(name);
        entity.setAccountType(AccountType.BANK);
        entity.setStartingBalance(startingBalance);
        return entity;
    }
}

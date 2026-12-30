package com.soham.expensetracker.service;

import com.soham.expensetracker.dto.IdealSummaryResponse;
import com.soham.expensetracker.dto.IdealTransactionRequest;
import com.soham.expensetracker.dto.StartIdealMonthRequest;
import com.soham.expensetracker.entity.CategoryEntity;
import com.soham.expensetracker.entity.CategoryScope;
import com.soham.expensetracker.entity.IdealMonthEntity;
import com.soham.expensetracker.entity.IdealTransactionEntity;
import com.soham.expensetracker.entity.IdealTxnType;
import com.soham.expensetracker.entity.RecurringConfirmationEntity;
import com.soham.expensetracker.entity.RecurringEntryEntity;
import com.soham.expensetracker.entity.SubcategoryEntity;
import com.soham.expensetracker.exception.DuplicateResourceException;
import com.soham.expensetracker.exception.InvalidRequestException;
import com.soham.expensetracker.exception.ResourceNotFoundException;
import com.soham.expensetracker.repository.CategoryRepository;
import com.soham.expensetracker.repository.IdealMonthRepository;
import com.soham.expensetracker.repository.IdealTransactionRepository;
import com.soham.expensetracker.repository.RecurringConfirmationRepository;
import com.soham.expensetracker.repository.SubcategoryRepository;
import com.soham.expensetracker.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class IdealServiceTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final LocalDate AUG_1 = LocalDate.of(2026, 8, 1);

    @Mock
    private IdealMonthRepository idealMonthRepository;
    @Mock
    private IdealTransactionRepository idealTransactionRepository;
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
    private IdealService idealService;

    @Test
    void startMonth_normalizesToFirstOfMonth() {
        when(idealMonthRepository.existsByUserIdAndMonth(USER_ID, AUG_1)).thenReturn(false);
        ArgumentCaptor<IdealMonthEntity> captor = ArgumentCaptor.forClass(IdealMonthEntity.class);
        when(idealMonthRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        var response = idealService.startMonth(
                USER_ID, new StartIdealMonthRequest("2026-08", new BigDecimal("25000.00")));

        assertThat(response.month()).isEqualTo("2026-08");
        verifySaved(captor);
        assertThat(captor.getValue().getMonth()).isEqualTo(AUG_1);
        assertThat(captor.getValue().getStartingIncoming()).isEqualByComparingTo("25000.00");
    }

    @Test
    void startMonth_duplicate_throwsConflict() {
        when(idealMonthRepository.existsByUserIdAndMonth(USER_ID, AUG_1)).thenReturn(true);

        assertThatThrownBy(() ->
                idealService.startMonth(USER_ID, new StartIdealMonthRequest("2026-08", BigDecimal.TEN)))
                .isInstanceOf(DuplicateResourceException.class)
                .hasMessageContaining("already been started");
    }

    @Test
    void addTransaction_withoutStartedMonth_throwsWithPrompt() {
        when(idealMonthRepository.findByUserIdAndMonth(USER_ID, AUG_1)).thenReturn(Optional.empty());

        assertThatThrownBy(() ->
                idealService.addTransaction(USER_ID, request(IdealTxnType.OUTGOING, "300", "2026-08-15")))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("2026-08")
                .hasMessageContaining("Start the month first");
    }

    @Test
    void addTransaction_actualOnlyCategory_rejected() {
        stubMonthExists(AUG_1);
        CategoryEntity salary = category("Salary", CategoryScope.ACTUAL);
        when(categoryRepository.findByUserIdAndId(USER_ID, salary.getId())).thenReturn(Optional.of(salary));

        IdealTransactionRequest request = new IdealTransactionRequest(
                IdealTxnType.INCOMING, new BigDecimal("50000"), salary.getId(), null,
                null, LocalDate.of(2026, 8, 5), null);

        assertThatThrownBy(() -> idealService.addTransaction(USER_ID, request))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("not available in the Ideal system");
    }

    @Test
    void addTransaction_subcategoryFromOtherCategory_rejected() {
        stubMonthExists(AUG_1);
        CategoryEntity food = category("Food", CategoryScope.BOTH);
        CategoryEntity travel = category("Travel", CategoryScope.BOTH);
        SubcategoryEntity airportTaxi = subcategory("Airport Taxi", travel);
        when(categoryRepository.findByUserIdAndId(USER_ID, food.getId())).thenReturn(Optional.of(food));
        when(subcategoryRepository.findByIdAndCategoryUserId(airportTaxi.getId(), USER_ID))
                .thenReturn(Optional.of(airportTaxi));

        IdealTransactionRequest request = new IdealTransactionRequest(
                IdealTxnType.OUTGOING, new BigDecimal("450"), food.getId(), airportTaxi.getId(),
                "Lunch", LocalDate.of(2026, 8, 15), null);

        assertThatThrownBy(() -> idealService.addTransaction(USER_ID, request))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("does not belong");
    }

    @Test
    void summary_overBudgetMath_isExact() {
        when(idealMonthRepository.findByUserIdAndMonth(USER_ID, AUG_1))
                .thenReturn(Optional.of(month(new BigDecimal("10000"))));
        when(idealTransactionRepository.sumTotalsByTypeBetween(USER_ID, AUG_1, LocalDate.of(2026, 8, 31)))
                .thenReturn(List.of(
                        totals(IdealTxnType.INCOMING, "12000"),
                        totals(IdealTxnType.OUTGOING, "23000")));

        IdealSummaryResponse summary = idealService.summary(USER_ID, "2026-08");

        assertThat(summary.totalIncoming()).isEqualByComparingTo("22000");
        assertThat(summary.additionalIncoming()).isEqualByComparingTo("12000");
        assertThat(summary.startingIncoming()).isEqualByComparingTo("10000");
        assertThat(summary.totalOutgoing()).isEqualByComparingTo("23000");
        assertThat(summary.budgetRemaining()).isEqualByComparingTo("-1000");
        assertThat(summary.overBudget()).isTrue();
        assertThat(summary.overBudgetAmount()).isEqualByComparingTo("1000");
        assertThat(summary.utilizationPercent()).isEqualByComparingTo("104.5");
    }

    @Test
    void summary_zeroIncoming_utilizationIsNull_notCrash() {
        when(idealMonthRepository.findByUserIdAndMonth(USER_ID, AUG_1)).thenReturn(Optional.empty());
        when(idealTransactionRepository.sumTotalsByTypeBetween(USER_ID, AUG_1, LocalDate.of(2026, 8, 31)))
                .thenReturn(List.of());

        IdealSummaryResponse summary = idealService.summary(USER_ID, "2026-08");

        assertThat(summary.monthStarted()).isFalse();
        assertThat(summary.budgetRemaining()).isEqualByComparingTo("0");
        assertThat(summary.overBudget()).isFalse();
        assertThat(summary.utilizationPercent()).isNull();
    }

    @Test
    void updateTransaction_movingAcrossMonths_requiresTargetMonth() {
        UUID txnId = UUID.randomUUID();
        when(idealTransactionRepository.findByUserIdAndId(USER_ID, txnId))
                .thenReturn(Optional.of(new com.soham.expensetracker.entity.IdealTransactionEntity()));
        when(idealMonthRepository.findByUserIdAndMonth(USER_ID, LocalDate.of(2026, 9, 1)))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() ->
                idealService.updateTransaction(USER_ID, txnId,
                        request(IdealTxnType.OUTGOING, "100", "2026-09-05")))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("No Ideal month started for 2026-09");
    }

    @Test
    void deleteTransaction_reopensLinkedRecurringConfirmation() {
        UUID txnId = UUID.randomUUID();
        IdealTransactionEntity txn = new IdealTransactionEntity();
        txn.setId(txnId);
        RecurringEntryEntity template = new RecurringEntryEntity();
        template.setId(UUID.randomUUID());
        template.setLastConfirmedMonth(AUG_1);
        RecurringConfirmationEntity conf = new RecurringConfirmationEntity();
        conf.setRecurringEntry(template);
        conf.setConfirmedMonth(AUG_1);

        when(idealTransactionRepository.findByUserIdAndId(USER_ID, txnId)).thenReturn(Optional.of(txn));
        when(recurringConfirmationRepository.findByIdealTransactionId(txnId)).thenReturn(Optional.of(conf));
        when(recurringConfirmationRepository.findLatestConfirmedMonth(template.getId()))
                .thenReturn(Optional.empty());

        idealService.deleteTransaction(USER_ID, txnId);

        verify(recurringConfirmationRepository).delete(conf);
        verify(recurringConfirmationRepository).flush();
        verify(idealTransactionRepository).delete(txn);
        assertThat(template.getLastConfirmedMonth()).isNull();
    }

    private IdealTransactionRequest request(IdealTxnType type, String amount, String date) {
        return new IdealTransactionRequest(
                type, new BigDecimal(amount), null, null, null, LocalDate.parse(date), null);
    }

    private void stubMonthExists(LocalDate firstOfMonth) {
        when(idealMonthRepository.findByUserIdAndMonth(USER_ID, firstOfMonth))
                .thenReturn(Optional.of(month(BigDecimal.ZERO)));
    }

    private IdealMonthEntity month(BigDecimal startingIncoming) {
        IdealMonthEntity entity = new IdealMonthEntity();
        entity.setId(UUID.randomUUID());
        entity.setMonth(AUG_1);
        entity.setStartingIncoming(startingIncoming);
        return entity;
    }

    private CategoryEntity category(String name, CategoryScope scope) {
        CategoryEntity entity = new CategoryEntity();
        entity.setId(UUID.randomUUID());
        entity.setName(name);
        entity.setScope(scope);
        return entity;
    }

    private SubcategoryEntity subcategory(String name, CategoryEntity category) {
        SubcategoryEntity entity = new SubcategoryEntity();
        entity.setId(UUID.randomUUID());
        entity.setName(name);
        entity.setCategory(category);
        return entity;
    }

    private static IdealTransactionRepository.TypeTotal totals(IdealTxnType type, String total) {
        return new IdealTransactionRepository.TypeTotal() {
            @Override
            public IdealTxnType getType() {
                return type;
            }

            @Override
            public BigDecimal getTotal() {
                return new BigDecimal(total);
            }
        };
    }

    private void verifySaved(ArgumentCaptor<IdealMonthEntity> captor) {
        org.mockito.Mockito.verify(idealMonthRepository).save(captor.capture());
    }
}

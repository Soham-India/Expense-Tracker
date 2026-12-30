package com.soham.expensetracker.service;

import com.soham.expensetracker.dto.ConfirmRecurringRequest;
import com.soham.expensetracker.dto.CreateRecurringRequest;
import com.soham.expensetracker.dto.IdealTransactionResponse;
import com.soham.expensetracker.dto.PrepareRecurringResponse;
import com.soham.expensetracker.entity.CategoryEntity;
import com.soham.expensetracker.entity.CategoryScope;
import com.soham.expensetracker.entity.IdealTxnType;
import com.soham.expensetracker.entity.RecurringConfirmationEntity;
import com.soham.expensetracker.entity.RecurringDomain;
import com.soham.expensetracker.entity.RecurringEntryEntity;
import com.soham.expensetracker.entity.UserEntity;
import com.soham.expensetracker.exception.DuplicateResourceException;
import com.soham.expensetracker.exception.InvalidRequestException;
import com.soham.expensetracker.repository.AccountRepository;
import com.soham.expensetracker.repository.ActualTransactionRepository;
import com.soham.expensetracker.repository.CategoryRepository;
import com.soham.expensetracker.repository.IdealTransactionRepository;
import com.soham.expensetracker.repository.RecurringConfirmationRepository;
import com.soham.expensetracker.repository.RecurringEntryRepository;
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
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RecurringServiceTest {

    private static final UUID USER_ID = UUID.randomUUID();

    @Mock
    private RecurringEntryRepository recurringEntryRepository;
    @Mock
    private RecurringConfirmationRepository recurringConfirmationRepository;
    @Mock
    private CategoryRepository categoryRepository;
    @Mock
    private SubcategoryRepository subcategoryRepository;
    @Mock
    private AccountRepository accountRepository;
    @Mock
    private IdealTransactionRepository idealTransactionRepository;
    @Mock
    private ActualTransactionRepository actualTransactionRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private UserTimeService userTimeService;
    @Mock
    private IdealService idealService;
    @Mock
    private ActualService actualService;

    @InjectMocks
    private RecurringService recurringService;

    @Test
    void create_idealTemplateWithAccount_rejected() {
        assertThatThrownBy(() -> recurringService.create(USER_ID,
                new CreateRecurringRequest(RecurringDomain.IDEAL, "OUTGOING", new BigDecimal("8000"),
                        null, null, UUID.randomUUID(), "Rent", 1)))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("cannot reference an account");
    }

    @Test
    void create_transferType_rejected() {
        assertThatThrownBy(() -> recurringService.create(USER_ID,
                new CreateRecurringRequest(RecurringDomain.ACTUAL, "TRANSFER", new BigDecimal("100"),
                        null, null, null, "Savings sweep", 5)))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("INCOMING or OUTGOING only");
    }

    @Test
    void create_scopeMismatch_rejected() {
        CategoryEntity idealOnly = new CategoryEntity();
        idealOnly.setId(UUID.randomUUID());
        idealOnly.setName("Wishlist");
        idealOnly.setScope(CategoryScope.IDEAL);
        when(categoryRepository.findByUserIdAndId(USER_ID, idealOnly.getId()))
                .thenReturn(Optional.of(idealOnly));
        when(userRepository.getReferenceById(USER_ID)).thenReturn(new com.soham.expensetracker.entity.UserEntity());

        assertThatThrownBy(() -> recurringService.create(USER_ID,
                new CreateRecurringRequest(RecurringDomain.ACTUAL, "OUTGOING", new BigDecimal("900"),
                        idealOnly.getId(), null, null, "Wishlist top-up", 10)))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("not available in the ACTUAL system");
    }

    @Test
    void confirm_secondTimeSameMonth_throwsConflict_evenAfterLaterMonthConfirmed() {
        RecurringEntryEntity template = template(RecurringDomain.ACTUAL, "OUTGOING");
        // Latest confirmed month moved on to September, but August still has a confirmation row (M2)
        template.setLastConfirmedMonth(LocalDate.of(2026, 9, 1));
        when(recurringEntryRepository.findLockedByUserIdAndId(USER_ID, template.getId()))
                .thenReturn(Optional.of(template));
        when(recurringConfirmationRepository.existsByRecurringEntryIdAndConfirmedMonth(
                template.getId(), LocalDate.of(2026, 8, 1)))
                .thenReturn(true);

        assertThatThrownBy(() -> recurringService.confirm(USER_ID, template.getId(),
                new ConfirmRecurringRequest("2026-08")))
                .isInstanceOf(DuplicateResourceException.class)
                .hasMessageContaining("already confirmed");
    }

    @Test
    void confirm_pausedTemplate_rejected() {
        RecurringEntryEntity template = template(RecurringDomain.ACTUAL, "OUTGOING");
        template.setActive(false);
        when(recurringEntryRepository.findLockedByUserIdAndId(USER_ID, template.getId()))
                .thenReturn(Optional.of(template));

        assertThatThrownBy(() -> recurringService.confirm(USER_ID, template.getId(),
                new ConfirmRecurringRequest("2026-08")))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("paused");
    }

    @Test
    void confirm_idealTemplate_delegatesToIdealService_withClampedDate_andSavesLinkedConfirmation() {
        RecurringEntryEntity template = template(RecurringDomain.IDEAL, "OUTGOING");
        template.setDayOfMonth((short) 31);
        UUID createdId = UUID.randomUUID();
        when(recurringEntryRepository.findLockedByUserIdAndId(USER_ID, template.getId()))
                .thenReturn(Optional.of(template));
        when(recurringConfirmationRepository.existsByRecurringEntryIdAndConfirmedMonth(
                template.getId(), LocalDate.of(2026, 2, 1)))
                .thenReturn(false);
        when(userRepository.getReferenceById(USER_ID)).thenReturn(new UserEntity());
        when(idealService.addTransaction(eq(USER_ID), any()))
                .thenReturn(new IdealTransactionResponse(
                        createdId, IdealTxnType.OUTGOING, new BigDecimal("8000"),
                        null, null, null, null, "Rent", LocalDate.of(2026, 2, 28),
                        "Recurring template", OffsetDateTime.now(), 0L));

        recurringService.confirm(USER_ID, template.getId(), new ConfirmRecurringRequest("2026-02"));

        verify(idealService).addTransaction(eq(USER_ID),
                org.mockito.ArgumentMatchers.argThat(req ->
                        req.date().equals(LocalDate.of(2026, 2, 28))
                                && req.amount().compareTo(new BigDecimal("8000")) == 0
                                && req.type() == IdealTxnType.OUTGOING));
        ArgumentCaptor<RecurringConfirmationEntity> confCaptor =
                ArgumentCaptor.forClass(RecurringConfirmationEntity.class);
        verify(recurringConfirmationRepository).saveAndFlush(confCaptor.capture());
        assertThat(confCaptor.getValue().getConfirmedMonth()).isEqualTo(LocalDate.of(2026, 2, 1));
        assertThat(template.getLastConfirmedMonth()).isEqualTo(LocalDate.of(2026, 2, 1));
    }

    @Test
    void confirm_earlierMonthAfterLaterMonth_doesNotRegressLastConfirmedMonth() {
        RecurringEntryEntity template = template(RecurringDomain.ACTUAL, "OUTGOING");
        template.setLastConfirmedMonth(LocalDate.of(2026, 3, 1));
        when(recurringEntryRepository.findLockedByUserIdAndId(USER_ID, template.getId()))
                .thenReturn(Optional.of(template));
        when(recurringConfirmationRepository.existsByRecurringEntryIdAndConfirmedMonth(
                template.getId(), LocalDate.of(2026, 1, 1)))
                .thenReturn(false);
        when(userRepository.getReferenceById(USER_ID)).thenReturn(new UserEntity());

        recurringService.confirm(USER_ID, template.getId(), new ConfirmRecurringRequest("2026-01"));

        assertThat(template.getLastConfirmedMonth()).isEqualTo(LocalDate.of(2026, 3, 1));
    }

    @Test
    void prepare_clampsDay_flagsMissingIdealMonth_andUsesConfirmationTable() {
        RecurringEntryEntity idealTemplate = template(RecurringDomain.IDEAL, "OUTGOING");
        idealTemplate.setDayOfMonth((short) 31);
        RecurringEntryEntity actualTemplate = template(RecurringDomain.ACTUAL, "OUTGOING");
        when(recurringEntryRepository.findByUserIdAndActiveTrueOrderByCreatedAtDesc(USER_ID))
                .thenReturn(List.of(idealTemplate, actualTemplate));
        when(idealService.listMonths(USER_ID)).thenReturn(List.of());
        when(recurringConfirmationRepository.findConfirmedTemplateIdsForMonth(
                USER_ID, LocalDate.of(2026, 2, 1)))
                .thenReturn(Set.of(actualTemplate.getId()));

        PrepareRecurringResponse response = recurringService.prepare(USER_ID, "2026-02");

        assertThat(response.templates()).hasSize(2);
        var preparedIdeal = response.templates().get(0);
        assertThat(preparedIdeal.targetDate()).isEqualTo(LocalDate.of(2026, 2, 28));
        assertThat(preparedIdeal.alreadyConfirmed()).isFalse();
        assertThat(preparedIdeal.blockReason()).isEqualTo("Start the Ideal month first");

        var preparedActual = response.templates().get(1);
        assertThat(preparedActual.alreadyConfirmed()).isTrue();
    }

    private RecurringEntryEntity template(RecurringDomain domain, String type) {
        RecurringEntryEntity entity = new RecurringEntryEntity();
        entity.setId(UUID.randomUUID());
        entity.setDomain(domain);
        entity.setType(type);
        entity.setAmount(new BigDecimal("8000"));
        entity.setDescription("Rent");
        entity.setDayOfMonth((short) 1);
        entity.setActive(true);
        return entity;
    }
}

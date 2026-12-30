package com.soham.expensetracker.repository;

import com.soham.expensetracker.entity.RecurringConfirmationEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public interface RecurringConfirmationRepository extends JpaRepository<RecurringConfirmationEntity, UUID> {

    boolean existsByRecurringEntryIdAndConfirmedMonth(UUID recurringEntryId, LocalDate confirmedMonth);

    @Query("""
            select rc.recurringEntry.id
            from RecurringConfirmationEntity rc
            where rc.user.id = :userId and rc.confirmedMonth = :confirmedMonth
            """)
    Set<UUID> findConfirmedTemplateIdsForMonth(@Param("userId") UUID userId,
                                               @Param("confirmedMonth") LocalDate confirmedMonth);

    @Query("""
            select rc.idealTransaction.id
            from RecurringConfirmationEntity rc
            where rc.user.id = :userId and rc.confirmedMonth = :confirmedMonth
              and rc.idealTransaction is not null
            """)
    Set<UUID> findIdealTransactionIdsForMonth(@Param("userId") UUID userId,
                                              @Param("confirmedMonth") LocalDate confirmedMonth);

    Optional<RecurringConfirmationEntity> findByActualTransactionId(UUID actualTransactionId);

    Optional<RecurringConfirmationEntity> findByIdealTransactionId(UUID idealTransactionId);

    @Query("""
            select max(rc.confirmedMonth)
            from RecurringConfirmationEntity rc
            where rc.recurringEntry.id = :templateId
            """)
    Optional<LocalDate> findLatestConfirmedMonth(@Param("templateId") UUID templateId);
}

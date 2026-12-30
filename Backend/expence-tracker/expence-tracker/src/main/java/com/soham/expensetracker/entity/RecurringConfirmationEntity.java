package com.soham.expensetracker.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Per-month confirmation record for a recurring template (M2, M14).
 * Linked to the generated Ideal or Actual transaction so deleting that
 * transaction automatically reopens the month via ON DELETE CASCADE.
 */
@Entity
@Table(name = "recurring_confirmations")
@Getter
@Setter
@NoArgsConstructor
public class RecurringConfirmationEntity {

    @Id
    @GeneratedValue
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private UserEntity user;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "recurring_entry_id", nullable = false)
    private RecurringEntryEntity recurringEntry;

    @Column(name = "confirmed_month", nullable = false)
    private LocalDate confirmedMonth;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "ideal_transaction_id")
    private IdealTransactionEntity idealTransaction;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "actual_transaction_id")
    private ActualTransactionEntity actualTransaction;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    @PrePersist
    void onCreate() {
        createdAt = OffsetDateTime.now();
    }
}

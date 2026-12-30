package com.soham.expensetracker.dto;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.soham.expensetracker.entity.ActualTxnType;
import com.soham.expensetracker.entity.PaymentMethod;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record ActualTransactionRequest(

        @NotNull(message = "Type is required (INCOMING, OUTGOING or TRANSFER)")
        ActualTxnType type,

        @NotNull(message = "Amount is required")
        @Positive(message = "Amount must be greater than zero")
        @Digits(integer = 12, fraction = 2, message = "Amount must have at most 12 digits and 2 decimal places")
        BigDecimal amount,

        UUID categoryId,

        UUID subcategoryId,

        UUID accountId,

        UUID transferToAccountId,

        PaymentMethod paymentMethod,

        @Size(max = 255, message = "Description must be at most 255 characters")
        String description,

        @NotNull(message = "Date is required")
        LocalDate date,

        @Size(max = 2000, message = "Notes must be at most 2000 characters")
        String notes,

        @PositiveOrZero(message = "version cannot be negative")
        Long version) {

    @JsonCreator
    public ActualTransactionRequest {
    }

    public ActualTransactionRequest(ActualTxnType type, BigDecimal amount, UUID categoryId,
                                    UUID subcategoryId, UUID accountId, UUID transferToAccountId,
                                    PaymentMethod paymentMethod, String description, LocalDate date, String notes) {
        this(type, amount, categoryId, subcategoryId, accountId, transferToAccountId,
                paymentMethod, description, date, notes, null);
    }
}

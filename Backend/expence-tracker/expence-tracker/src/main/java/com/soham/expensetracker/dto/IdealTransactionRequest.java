package com.soham.expensetracker.dto;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.soham.expensetracker.entity.IdealTxnType;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record IdealTransactionRequest(

        @NotNull(message = "Type is required (INCOMING or OUTGOING)")
        IdealTxnType type,

        @NotNull(message = "Amount is required")
        @Positive(message = "Amount must be greater than zero")
        @Digits(integer = 12, fraction = 2, message = "Amount must have at most 12 digits and 2 decimal places")
        BigDecimal amount,

        UUID categoryId,

        UUID subcategoryId,

        @Size(max = 255, message = "Description must be at most 255 characters")
        String description,

        @NotNull(message = "Date is required")
        LocalDate date,

        @Size(max = 2000, message = "Notes must be at most 2000 characters")
        String notes,

        @PositiveOrZero(message = "version cannot be negative")
        Long version) {

    @JsonCreator
    public IdealTransactionRequest {
    }

    public IdealTransactionRequest(IdealTxnType type, BigDecimal amount, UUID categoryId,
                                   UUID subcategoryId, String description, LocalDate date, String notes) {
        this(type, amount, categoryId, subcategoryId, description, date, notes, null);
    }
}

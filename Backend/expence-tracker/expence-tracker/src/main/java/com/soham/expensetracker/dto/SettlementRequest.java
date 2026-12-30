package com.soham.expensetracker.dto;

import com.fasterxml.jackson.annotation.JsonCreator;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record SettlementRequest(

        @NotNull(message = "fromPersonId is required (who is paying)")
        UUID fromPersonId,

        @NotNull(message = "toPersonId is required (who is being paid)")
        UUID toPersonId,

        @NotNull(message = "Amount is required")
        @Positive(message = "Amount must be greater than zero")
        @Digits(integer = 12, fraction = 2, message = "Amount must have at most 12 digits and 2 decimal places")
        BigDecimal amount,

        @NotNull(message = "Date is required")
        LocalDate date,

        @Size(max = 255, message = "Note must be at most 255 characters")
        String note,

        UUID actualTransactionId,

        @PositiveOrZero(message = "version cannot be negative")
        Long version) {

    @JsonCreator
    public SettlementRequest {
    }

    public SettlementRequest(UUID fromPersonId, UUID toPersonId, BigDecimal amount,
                             LocalDate date, String note, UUID actualTransactionId) {
        this(fromPersonId, toPersonId, amount, date, note, actualTransactionId, null);
    }
}

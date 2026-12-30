package com.soham.expensetracker.dto;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.soham.expensetracker.entity.SplitMethod;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record SplitExpenseRequest(

        UUID groupId,

        @NotNull(message = "createdByPersonId is required (who is recording this expense)")
        UUID createdByPersonId,

        @Size(max = 255, message = "Description must be at most 255 characters")
        String description,

        @NotNull(message = "Total amount is required")
        @Positive(message = "Total amount must be greater than zero")
        @Digits(integer = 12, fraction = 2, message = "Total amount must have at most 12 digits and 2 decimal places")
        BigDecimal totalAmount,

        SplitMethod splitMethod,

        @NotNull(message = "Date is required")
        LocalDate date,

        @Valid
        @NotNull(message = "participants is required")
        @NotEmpty(message = "At least one participant is required")
        List<ParticipantInput> participants,

        @PositiveOrZero(message = "version cannot be negative")
        Long version) {

    @JsonCreator
    public SplitExpenseRequest {
        if (splitMethod == null) {
            splitMethod = SplitMethod.EQUAL;
        }
    }

    public SplitExpenseRequest(UUID groupId, UUID createdByPersonId, String description,
                               BigDecimal totalAmount, SplitMethod splitMethod, LocalDate date,
                               List<ParticipantInput> participants) {
        this(groupId, createdByPersonId, description, totalAmount, splitMethod, date, participants, null);
    }

    public record ParticipantInput(

            @NotNull(message = "personId is required for every participant")
            UUID personId,

            @PositiveOrZero(message = "paidAmount cannot be negative")
            @Digits(integer = 12, fraction = 2, message = "Paid amount must have at most 12 digits and 2 decimal places")
            BigDecimal paidAmount,

            @PositiveOrZero(message = "shareValue cannot be negative")
            BigDecimal shareValue) {
    }
}

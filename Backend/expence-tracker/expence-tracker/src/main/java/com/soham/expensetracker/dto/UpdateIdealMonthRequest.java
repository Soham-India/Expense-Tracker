package com.soham.expensetracker.dto;

import com.fasterxml.jackson.annotation.JsonCreator;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

import java.math.BigDecimal;

public record UpdateIdealMonthRequest(

        @NotNull(message = "Starting incoming is required (use 0 if none)")
        @DecimalMin(value = "0.00", message = "Starting incoming cannot be negative")
        @Digits(integer = 12, fraction = 2, message = "Starting incoming must have at most 12 digits and 2 decimal places")
        BigDecimal startingIncoming,

        @PositiveOrZero(message = "version cannot be negative")
        Long version) {

    @JsonCreator
    public UpdateIdealMonthRequest {
    }

    public UpdateIdealMonthRequest(BigDecimal startingIncoming) {
        this(startingIncoming, null);
    }
}

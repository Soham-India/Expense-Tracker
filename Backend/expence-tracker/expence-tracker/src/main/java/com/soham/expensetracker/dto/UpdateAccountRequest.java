package com.soham.expensetracker.dto;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.soham.expensetracker.entity.AccountType;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record UpdateAccountRequest(

        @NotBlank(message = "Name is required")
        @Size(max = 80, message = "Name must be at most 80 characters")
        String name,

        @NotNull(message = "Account type is required (BANK, CASH, UPI, CARD or OTHER)")
        AccountType accountType,

        @DecimalMin(value = "0.00", message = "Starting balance cannot be negative")
        BigDecimal startingBalance,

        @NotNull(message = "archived is required (true or false)")
        Boolean archived,

        @PositiveOrZero(message = "version cannot be negative")
        Long version) {

    @JsonCreator
    public UpdateAccountRequest {
    }

    public UpdateAccountRequest(String name, AccountType accountType, BigDecimal startingBalance, Boolean archived) {
        this(name, accountType, startingBalance, archived, null);
    }
}

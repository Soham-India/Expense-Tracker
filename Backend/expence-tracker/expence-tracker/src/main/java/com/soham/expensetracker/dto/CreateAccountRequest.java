package com.soham.expensetracker.dto;

import com.soham.expensetracker.entity.AccountType;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record CreateAccountRequest(

        @NotBlank(message = "Name is required")
        @Size(max = 80, message = "Name must be at most 80 characters")
        String name,

        @NotNull(message = "Account type is required (BANK, CASH, UPI, CARD or OTHER)")
        AccountType accountType,

        @Digits(integer = 12, fraction = 2, message = "Starting balance must have at most 12 digits and 2 decimal places")
        BigDecimal startingBalance) {
}

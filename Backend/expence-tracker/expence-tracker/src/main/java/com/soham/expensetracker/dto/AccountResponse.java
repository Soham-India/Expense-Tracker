package com.soham.expensetracker.dto;

import com.soham.expensetracker.entity.AccountType;

import java.math.BigDecimal;
import java.util.UUID;

public record AccountResponse(
        UUID id,
        String name,
        AccountType accountType,
        BigDecimal startingBalance,
        boolean archived,
        BigDecimal totalInflow,
        BigDecimal totalOutflow,
        BigDecimal currentBalance,
        Long version) {
}

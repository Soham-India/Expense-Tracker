package com.soham.expensetracker.dto;

import com.soham.expensetracker.entity.CategoryScope;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CreateCategoryRequest(

        @NotBlank(message = "Name is required")
        @Size(max = 80, message = "Name must be at most 80 characters")
        String name,

        @NotNull(message = "Scope is required (IDEAL, ACTUAL or BOTH)")
        CategoryScope scope) {
}

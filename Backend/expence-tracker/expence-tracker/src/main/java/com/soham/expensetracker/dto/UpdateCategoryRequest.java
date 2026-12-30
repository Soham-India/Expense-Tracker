package com.soham.expensetracker.dto;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.soham.expensetracker.entity.CategoryScope;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

public record UpdateCategoryRequest(

        @NotBlank(message = "Name is required")
        @Size(max = 80, message = "Name must be at most 80 characters")
        String name,

        @NotNull(message = "Scope is required (IDEAL, ACTUAL or BOTH)")
        CategoryScope scope,

        @NotNull(message = "isHidden is required (true or false)")
        Boolean hidden,

        @PositiveOrZero(message = "version cannot be negative")
        Long version) {

    @JsonCreator
    public UpdateCategoryRequest {
    }

    public UpdateCategoryRequest(String name, CategoryScope scope, Boolean hidden) {
        this(name, scope, hidden, null);
    }
}

package com.soham.expensetracker.dto;

import com.fasterxml.jackson.annotation.JsonCreator;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

public record UpdateSubcategoryRequest(

        @NotBlank(message = "Name is required")
        @Size(max = 80, message = "Name must be at most 80 characters")
        String name,

        @NotNull(message = "isHidden is required (true or false)")
        Boolean hidden,

        @PositiveOrZero(message = "version cannot be negative")
        Long version) {

    @JsonCreator
    public UpdateSubcategoryRequest {
    }

    public UpdateSubcategoryRequest(String name, Boolean hidden) {
        this(name, hidden, null);
    }
}

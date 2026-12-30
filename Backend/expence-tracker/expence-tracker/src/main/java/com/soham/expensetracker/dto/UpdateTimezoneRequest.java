package com.soham.expensetracker.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record UpdateTimezoneRequest(

        @NotBlank(message = "Time zone is required")
        @Size(max = 64, message = "Time zone must be at most 64 characters")
        String timezone) {
}

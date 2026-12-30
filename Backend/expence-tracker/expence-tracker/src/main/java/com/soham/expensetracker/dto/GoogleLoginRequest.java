package com.soham.expensetracker.dto;

import com.fasterxml.jackson.annotation.JsonCreator;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record GoogleLoginRequest(

        @NotBlank(message = "Google credential is required")
        @Size(max = 4096, message = "Google credential is too long")
        String credential,

        @Size(max = 64, message = "Time zone must be at most 64 characters")
        String timezone) {

    @JsonCreator
    public GoogleLoginRequest {
    }

    public GoogleLoginRequest(String credential) {
        this(credential, null);
    }
}

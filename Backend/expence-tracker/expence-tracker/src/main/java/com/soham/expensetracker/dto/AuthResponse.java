package com.soham.expensetracker.dto;

public record AuthResponse(String token, String tokenType, long expiresInMs, UserResponse user) {
}

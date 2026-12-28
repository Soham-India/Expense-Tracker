package com.soham.expencetracker.dto;

/**
 * {@code passwordRemoved} is true when linking discarded a password that was
 * set before anyone had proven ownership of the email address.
 */
public record GoogleAuthResponse(
        String token,
        String tokenType,
        long expiresInMs,
        UserResponse user,
        boolean passwordRemoved) {

    public static GoogleAuthResponse from(AuthResponse auth, boolean passwordRemoved) {
        return new GoogleAuthResponse(
                auth.token(), auth.tokenType(), auth.expiresInMs(), auth.user(), passwordRemoved);
    }
}

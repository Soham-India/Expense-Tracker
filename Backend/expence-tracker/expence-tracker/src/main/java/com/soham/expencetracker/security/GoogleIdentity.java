package com.soham.expencetracker.security;

/**
 * Claims taken from a verified Google ID token. {@code name} may be null.
 */
public record GoogleIdentity(String sub, String email, String name) {
}

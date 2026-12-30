package com.soham.expensetracker.exception;

import org.springframework.http.HttpStatus;

/**
 * 409 Conflict for optimistic locking mismatches and duplicate/conflicting
 * idempotent requests (E5).
 */
public class ConflictException extends ApiException {

    public ConflictException(String message) {
        super(HttpStatus.CONFLICT, message);
    }
}

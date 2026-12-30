package com.soham.expensetracker.exception;

import org.springframework.http.HttpStatus;

public class GoogleSignInUnavailableException extends ApiException {

    public GoogleSignInUnavailableException(String message) {
        super(HttpStatus.SERVICE_UNAVAILABLE, message);
    }
}

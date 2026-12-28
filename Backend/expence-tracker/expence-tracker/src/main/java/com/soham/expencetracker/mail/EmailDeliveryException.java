package com.soham.expencetracker.mail;

/** Its message must be safe to log: no recipient, token or API key. */
public class EmailDeliveryException extends RuntimeException {

    public EmailDeliveryException(String message) {
        super(message);
    }
}

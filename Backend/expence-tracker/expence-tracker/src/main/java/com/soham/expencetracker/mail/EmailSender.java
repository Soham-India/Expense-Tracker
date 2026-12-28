package com.soham.expencetracker.mail;

/** Sends one email, blocking until the provider accepts it. Chosen by app.mail.provider. */
public interface EmailSender {

    void send(EmailMessage message);

    /** Log-safe summary of a failed send; other exceptions' messages may contain the recipient. */
    static String describe(Exception e) {
        return e instanceof EmailDeliveryException ? e.getMessage() : e.getClass().getName();
    }
}

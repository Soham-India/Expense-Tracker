package com.soham.expensetracker.mail;

import lombok.extern.slf4j.Slf4j;

@Slf4j
public class DisabledEmailSender implements EmailSender {

    @Override
    public void send(EmailMessage message) {
        log.error("Email \"{}\" not sent: mail is not configured, set MAIL_PROVIDER", message.subject());
    }
}

package com.soham.expensetracker.mail;

import lombok.extern.slf4j.Slf4j;

/** Local development only: the console output contains working reset links. */
@Slf4j
public class LogEmailSender implements EmailSender {

    public LogEmailSender() {
        log.warn("app.mail.provider=log: emails, including reset links, are printed to the console. "
                + "Never use this in production.");
    }

    @Override
    public void send(EmailMessage message) {
        log.info("Email to {}\nSubject: {}\n\n{}", message.to(), message.subject(), message.text());
    }
}

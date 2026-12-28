package com.soham.expencetracker.mail;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.mail.javamail.JavaMailSender;
import tools.jackson.databind.ObjectMapper;

import java.util.Locale;

@Configuration
public class MailConfig {

    // Boot creates no JavaMailSender when spring.mail.host is blank, hence ObjectProvider.
    @Bean
    public EmailSender emailSender(AppMailProperties properties,
                                   ObjectProvider<JavaMailSender> javaMailSender,
                                   ObjectMapper objectMapper) {
        String provider = properties.provider().trim().toLowerCase(Locale.ROOT);
        return switch (provider) {
            case "" -> new DisabledEmailSender();
            case "log" -> new LogEmailSender();
            case "smtp" -> {
                String from = require(properties.from(), provider, "MAIL_FROM or MAIL_USERNAME");
                JavaMailSender sender = javaMailSender.getIfAvailable();
                if (sender == null) {
                    throw new IllegalStateException("app.mail.provider=smtp needs MAIL_HOST to be set");
                }
                yield new SmtpEmailSender(sender, from, properties.fromName());
            }
            case "brevo" -> new BrevoEmailSender(
                    BrevoEmailSender.API_URL,
                    require(properties.brevoApiKey(), provider, "BREVO_API_KEY"),
                    require(properties.from(), provider, "MAIL_FROM"),
                    properties.fromName(),
                    objectMapper);
            default -> throw new IllegalStateException("Unknown app.mail.provider '" + provider
                    + "': use smtp, brevo, log, or leave it blank to disable mail");
        };
    }

    private String require(String value, String provider, String variable) {
        if (value.isBlank()) {
            throw new IllegalStateException("app.mail.provider=" + provider + " needs " + variable + " to be set");
        }
        return value.trim();
    }
}

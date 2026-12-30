package com.soham.expensetracker.mail;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties(prefix = "app.mail")
public record AppMailProperties(
        @DefaultValue("") String provider,
        @DefaultValue("") String from,
        @DefaultValue("Expense Tracker") String fromName,
        @DefaultValue("") String brevoApiKey) {
}

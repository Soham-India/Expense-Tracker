package com.soham.expencetracker.mail;

import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

class PasswordResetEmailTest {

    private static final String LINK = "https://app.example.com/reset-password#token=abc";

    @Test
    void create_escapesTheDisplayNameInHtml() {
        EmailMessage email = PasswordResetEmail.create(
                "bob@example.com", "<b>Bob</b>\n& co", LINK, Duration.ofMinutes(30));

        assertThat(email.html()).contains("Hi &lt;b&gt;Bob&lt;/b&gt; &amp; co,").doesNotContain("<b>");
        assertThat(email.text()).contains("Hi <b>Bob</b> & co,");
    }

    @Test
    void create_describesTheLifetime() {
        assertThat(textFor(Duration.ofMinutes(30))).contains("expires in 30 minutes.");
        assertThat(textFor(Duration.ofHours(1))).contains("expires in 1 hour.");
        assertThat(textFor(Duration.ofMinutes(90))).contains("expires in 90 minutes.");
    }

    private String textFor(Duration validFor) {
        return PasswordResetEmail.create("bob@example.com", "Bob", LINK, validFor).text();
    }
}

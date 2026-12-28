package com.soham.expencetracker.mail;

import org.springframework.web.util.HtmlUtils;

import java.time.Duration;

public final class PasswordResetEmail {

    private PasswordResetEmail() {
    }

    public static EmailMessage create(String to, String displayName, String link, Duration validFor) {
        String name = displayName.replaceAll("[\\p{Cntrl}\\s]+", " ").trim();
        String lifetime = describe(validFor);
        String text = """
                Hi %s,

                We received a request to reset your Expense Tracker password. Open this link to choose a new one:

                %s

                The link works once and expires in %s.
                If you didn't ask for this, ignore this email and your password stays the same.
                """.formatted(name, link, lifetime);
        String html = """
                <div style="font-family:Arial,sans-serif;font-size:15px;line-height:1.5;color:#222222;max-width:480px">
                <p>Hi %1$s,</p>
                <p>We received a request to reset your Expense Tracker password.</p>
                <p style="margin:24px 0"><a href="%2$s" style="display:inline-block;padding:12px 20px;\
                background-color:#1f4fd8;color:#ffffff;text-decoration:none;border-radius:6px">Reset password</a></p>
                <p>Or open this link:<br><a href="%2$s" style="color:#1f4fd8;word-break:break-all">%2$s</a></p>
                <p>The link works once and expires in %3$s. If you didn't ask for this, \
                ignore this email and your password stays the same.</p>
                </div>
                """.formatted(HtmlUtils.htmlEscape(name, "UTF-8"), HtmlUtils.htmlEscape(link, "UTF-8"), lifetime);
        return new EmailMessage(to, "Reset your Expense Tracker password", text, html);
    }

    private static String describe(Duration duration) {
        long minutes = Math.max(1, duration.toMinutes());
        boolean wholeHours = minutes % 60 == 0;
        long amount = wholeHours ? minutes / 60 : minutes;
        return amount + (wholeHours ? " hour" : " minute") + (amount == 1 ? "" : "s");
    }
}

package com.soham.expensetracker.mail;

public record EmailMessage(String to, String subject, String text, String html) {
}

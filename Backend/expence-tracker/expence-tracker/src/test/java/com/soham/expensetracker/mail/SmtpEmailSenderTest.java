package com.soham.expensetracker.mail;

import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;

import java.io.ByteArrayOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SmtpEmailSenderTest {

    @Test
    void send_buildsTextAndHtmlAlternatives() throws Exception {
        JavaMailSender mailSender = mock(JavaMailSender.class);
        when(mailSender.createMimeMessage()).thenReturn(new JavaMailSenderImpl().createMimeMessage());

        new SmtpEmailSender(mailSender, "noreply@example.com", "Expense Tracker")
                .send(new EmailMessage("bob@example.com", "Subject", "plain body", "<p>html body</p>"));

        ArgumentCaptor<MimeMessage> captor = ArgumentCaptor.forClass(MimeMessage.class);
        verify(mailSender).send(captor.capture());
        MimeMessage mime = captor.getValue();
        assertThat(mime.getFrom()).containsExactly(new InternetAddress("noreply@example.com", "Expense Tracker"));
        assertThat(mime.getAllRecipients()).containsExactly(new InternetAddress("bob@example.com"));
        ByteArrayOutputStream raw = new ByteArrayOutputStream();
        mime.writeTo(raw);
        assertThat(raw.toString()).contains("multipart/alternative", "plain body", "<p>html body</p>");
    }
}

package com.soham.expencetracker.mail;

import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;

/** Brevo's HTTPS API, for hosts that block outgoing SMTP. */
public class BrevoEmailSender implements EmailSender {

    static final URI API_URL = URI.create("https://api.brevo.com/v3/smtp/email");

    private final HttpClient client = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();
    private final URI url;
    private final String apiKey;
    private final String from;
    private final String fromName;
    private final ObjectMapper objectMapper;

    public BrevoEmailSender(URI url, String apiKey, String from, String fromName, ObjectMapper objectMapper) {
        this.url = url;
        this.apiKey = apiKey;
        this.from = from;
        this.fromName = fromName;
        this.objectMapper = objectMapper;
    }

    @Override
    public void send(EmailMessage message) {
        String body = objectMapper.writeValueAsString(Map.of(
                "sender", Map.of("name", fromName, "email", from),
                "to", List.of(Map.of("email", message.to())),
                "subject", message.subject(),
                "htmlContent", message.html(),
                "textContent", message.text()));
        HttpRequest request = HttpRequest.newBuilder(url)
                .timeout(Duration.ofSeconds(15))
                .header("api-key", apiKey)
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        int status;
        try {
            status = client.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new EmailDeliveryException("interrupted while calling Brevo");
        } catch (IOException e) {
            throw new EmailDeliveryException("could not reach Brevo (" + e.getClass().getSimpleName() + ")");
        }
        if (status < 200 || status >= 300) {
            throw new EmailDeliveryException("Brevo returned HTTP " + status);
        }
    }
}

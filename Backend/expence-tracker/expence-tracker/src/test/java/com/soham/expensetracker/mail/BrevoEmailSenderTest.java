package com.soham.expensetracker.mail;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BrevoEmailSenderTest {

    private final ObjectMapper objectMapper = JsonMapper.builder().build();
    private HttpServer server;
    private BrevoEmailSender sender;
    private volatile int responseStatus = 201;
    private volatile String method;
    private volatile String apiKey;
    private volatile String contentType;
    private volatile String body;

    @BeforeEach
    void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/v3/smtp/email", exchange -> {
            method = exchange.getRequestMethod();
            apiKey = exchange.getRequestHeaders().getFirst("api-key");
            contentType = exchange.getRequestHeaders().getFirst("Content-Type");
            body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(responseStatus, -1);
            exchange.close();
        });
        server.start();
        URI url = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/v3/smtp/email");
        sender = new BrevoEmailSender(url, "test-key", "noreply@example.com", "Expense Tracker", objectMapper);
    }

    @AfterEach
    void tearDown() {
        server.stop(0);
    }

    @Test
    void send_postsTheDocumentedRequest() {
        sender.send(new EmailMessage("bob@example.com", "Subject", "Text é", "<p>Html</p>"));

        assertThat(method).isEqualTo("POST");
        assertThat(apiKey).isEqualTo("test-key");
        assertThat(contentType).isEqualTo("application/json");
        JsonNode expected = objectMapper.readTree("""
                {"sender": {"name": "Expense Tracker", "email": "noreply@example.com"},
                 "to": [{"email": "bob@example.com"}],
                 "subject": "Subject",
                 "htmlContent": "<p>Html</p>",
                 "textContent": "Text é"}""");
        assertThat(objectMapper.readTree(body)).isEqualTo(expected);
    }

    @Test
    void send_errorStatus_throwsWithoutLeakingTheKeyOrRecipient() {
        responseStatus = 401;

        assertThatThrownBy(() -> sender.send(new EmailMessage("bob@example.com", "S", "T", "H")))
                .isInstanceOf(EmailDeliveryException.class)
                .hasMessage("Brevo returned HTTP 401");
    }
}

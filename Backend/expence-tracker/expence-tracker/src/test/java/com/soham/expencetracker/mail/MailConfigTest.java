package com.soham.expencetracker.mail;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

class MailConfigTest {

    @Configuration
    @EnableConfigurationProperties(AppMailProperties.class)
    static class Properties {
    }

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(Properties.class, MailConfig.class)
            .withBean(ObjectMapper.class, () -> JsonMapper.builder().build());

    @Test
    void blankProvider_startsWithMailDisabled() {
        runner.withPropertyValues("app.mail.provider=", "app.mail.from=", "app.mail.brevo-api-key=")
                .run(context -> assertThat(context).getBean(EmailSender.class)
                        .isInstanceOf(DisabledEmailSender.class));
    }

    @Test
    void knownProviders_selectTheirSender() {
        runner.withPropertyValues("app.mail.provider=log")
                .run(context -> assertThat(context).getBean(EmailSender.class).isInstanceOf(LogEmailSender.class));
        runner.withPropertyValues("app.mail.provider=brevo", "app.mail.from=a@example.com", "app.mail.brevo-api-key=k")
                .run(context -> assertThat(context).getBean(EmailSender.class).isInstanceOf(BrevoEmailSender.class));
        runner.withPropertyValues("app.mail.provider=SMTP", "app.mail.from=a@example.com")
                .withBean(JavaMailSender.class, JavaMailSenderImpl::new)
                .run(context -> assertThat(context).getBean(EmailSender.class).isInstanceOf(SmtpEmailSender.class));
    }

    @Test
    void unknownOrIncompleteProvider_failsStartup() {
        runner.withPropertyValues("app.mail.provider=sendgrid")
                .run(context -> assertThat(context).getFailure().rootCause()
                        .hasMessageContaining("Unknown app.mail.provider 'sendgrid'"));
        runner.withPropertyValues("app.mail.provider=brevo", "app.mail.from=a@example.com")
                .run(context -> assertThat(context).getFailure().rootCause()
                        .hasMessageContaining("BREVO_API_KEY"));
        runner.withPropertyValues("app.mail.provider=smtp", "app.mail.from=a@example.com")
                .run(context -> assertThat(context).getFailure().rootCause()
                        .hasMessageContaining("MAIL_HOST"));
    }
}

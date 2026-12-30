package com.soham.expensetracker.service;

import com.soham.expensetracker.dto.ResetPasswordRequest;
import com.soham.expensetracker.entity.PasswordResetTokenEntity;
import com.soham.expensetracker.entity.UserEntity;
import com.soham.expensetracker.exception.InvalidRequestException;
import com.soham.expensetracker.mail.EmailDeliveryException;
import com.soham.expensetracker.mail.EmailMessage;
import com.soham.expensetracker.mail.EmailSender;
import com.soham.expensetracker.repository.PasswordResetTokenRepository;
import com.soham.expensetracker.repository.UserLockRepository;
import com.soham.expensetracker.service.PasswordResetTokenService.IssuedToken;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Optional;
import java.util.Queue;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PasswordResetServiceTest {

    private static final String INVALID_LINK =
            "This reset link is invalid or has expired. Request a new one.";

    @Mock
    private PasswordResetTokenService tokenService;
    @Mock
    private PasswordResetTokenRepository tokenRepository;
    @Mock
    private UserLockRepository userLockRepository;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private EmailSender emailSender;

    private final Queue<Runnable> queued = new ArrayDeque<>();
    private PasswordResetService service;

    @BeforeEach
    void setUp() {
        service = new PasswordResetService(tokenService, tokenRepository, userLockRepository, passwordEncoder,
                emailSender, queued::add, "https://app.example.com/", Duration.ofMinutes(30));
    }

    @Test
    void requestReset_doesNothingOnTheCallingThread() {
        service.requestReset("bob@example.com");

        verifyNoInteractions(tokenService, emailSender);
        assertThat(queued).hasSize(1);
    }

    @Test
    void requestReset_unknownEmail_sendsNothing() {
        when(tokenService.issue("ghost@example.com")).thenReturn(Optional.empty());

        service.requestReset("ghost@example.com");
        queued.remove().run();

        verifyNoInteractions(emailSender);
    }

    @Test
    void requestReset_knownEmail_sendsLinkWithTokenInFragment() {
        givenIssuedToken();

        service.requestReset("Bob@Example.com");
        queued.remove().run();

        ArgumentCaptor<EmailMessage> captor = ArgumentCaptor.forClass(EmailMessage.class);
        verify(emailSender).send(captor.capture());
        EmailMessage email = captor.getValue();
        assertThat(email.to()).isEqualTo("bob@example.com");
        assertThat(email.text())
                .contains("\nhttps://app.example.com/reset-password#token=raw-token\n")
                .contains("30 minutes");
        assertThat(email.html())
                .contains("href=\"https://app.example.com/reset-password#token=raw-token\"");
    }

    @Test
    void requestReset_mailFailure_isSwallowed() {
        givenIssuedToken();
        doThrow(new EmailDeliveryException("Brevo returned HTTP 500")).when(emailSender).send(any());

        service.requestReset("bob@example.com");

        assertThatCode(() -> queued.remove().run()).doesNotThrowAnyException();
    }

    @Test
    void resetPassword_setsPassword_verifiesEmail_andRevokesSessionsAndOtherTokens() {
        UserEntity user = googleOnlyUser();
        PasswordResetTokenEntity token = givenStoredToken(user);
        when(tokenRepository.consume(eq(token.getId()), any())).thenReturn(1);
        when(passwordEncoder.encode("new-password")).thenReturn("new-hash");

        service.resetPassword(new ResetPasswordRequest("raw-token", "new-password"));

        assertThat(user.getPasswordHash()).isEqualTo("new-hash");
        assertThat(user.isEmailVerified()).isTrue();
        assertThat(user.getTokenVersion()).isEqualTo(4);
        verify(tokenRepository).invalidateAllForUser(eq(user.getId()), any());
    }

    @Test
    void resetPassword_unknownToken_isRejected() {
        when(tokenRepository.findByTokenHash(any())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.resetPassword(new ResetPasswordRequest("nope", "new-password")))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessage(INVALID_LINK);
    }

    @Test
    void resetPassword_usedOrExpiredToken_isRejected_withoutChangingTheUser() {
        UserEntity user = googleOnlyUser();
        PasswordResetTokenEntity token = givenStoredToken(user);
        when(tokenRepository.consume(eq(token.getId()), any())).thenReturn(0);

        assertThatThrownBy(() -> service.resetPassword(new ResetPasswordRequest("raw-token", "new-password")))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessage(INVALID_LINK);

        assertThat(user.getPasswordHash()).isNull();
        assertThat(user.getTokenVersion()).isEqualTo(3);
        verify(passwordEncoder, never()).encode(any());
    }

    @Test
    void resetPassword_over72Bytes_isRejected_withoutUsingTheToken() {
        // 40 characters, 80 bytes in UTF-8
        String password = "é".repeat(40);

        assertThatThrownBy(() -> service.resetPassword(new ResetPasswordRequest("raw-token", password)))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("too long");

        verifyNoInteractions(tokenRepository, passwordEncoder);
    }

    private void givenIssuedToken() {
        when(tokenService.issue("bob@example.com")).thenReturn(Optional.of(
                new IssuedToken(UUID.randomUUID(), "bob@example.com", "Bob", "raw-token")));
    }

    private PasswordResetTokenEntity givenStoredToken(UserEntity user) {
        PasswordResetTokenEntity token = new PasswordResetTokenEntity();
        token.setId(UUID.randomUUID());
        token.setUserId(user.getId());
        when(tokenRepository.findByTokenHash(PasswordResetTokenService.hash("raw-token")))
                .thenReturn(Optional.of(token));
        when(userLockRepository.lockById(user.getId())).thenReturn(Optional.of(user));
        return token;
    }

    private UserEntity googleOnlyUser() {
        UserEntity user = new UserEntity();
        user.setId(UUID.randomUUID());
        user.setEmail("bob@example.com");
        user.setDisplayName("Bob");
        user.setTokenVersion(3);
        return user;
    }
}

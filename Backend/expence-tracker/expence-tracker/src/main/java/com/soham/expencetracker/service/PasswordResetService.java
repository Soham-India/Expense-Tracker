package com.soham.expencetracker.service;

import com.soham.expencetracker.config.PasswordResetExecutorConfig;
import com.soham.expencetracker.dto.ResetPasswordRequest;
import com.soham.expencetracker.entity.PasswordResetTokenEntity;
import com.soham.expencetracker.entity.UserEntity;
import com.soham.expencetracker.exception.InvalidRequestException;
import com.soham.expencetracker.mail.EmailSender;
import com.soham.expencetracker.mail.PasswordResetEmail;
import com.soham.expencetracker.repository.PasswordResetTokenRepository;
import com.soham.expencetracker.repository.UserLockRepository;
import com.soham.expencetracker.service.PasswordResetTokenService.IssuedToken;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.concurrent.Executor;

@Slf4j
@Service
public class PasswordResetService {

    private static final int BCRYPT_MAX_BYTES = 72;

    private final PasswordResetTokenService tokenService;
    private final PasswordResetTokenRepository tokenRepository;
    private final UserLockRepository userLockRepository;
    private final PasswordEncoder passwordEncoder;
    private final EmailSender emailSender;
    private final Executor executor;
    private final String resetPageUrl;
    private final Duration tokenTtl;

    public PasswordResetService(PasswordResetTokenService tokenService,
                                PasswordResetTokenRepository tokenRepository,
                                UserLockRepository userLockRepository,
                                PasswordEncoder passwordEncoder,
                                EmailSender emailSender,
                                @Qualifier(PasswordResetExecutorConfig.EXECUTOR) Executor executor,
                                @Value("${app.frontend-url}") String frontendUrl,
                                @Value("${app.password-reset.token-ttl}") Duration tokenTtl) {
        this.tokenService = tokenService;
        this.tokenRepository = tokenRepository;
        this.userLockRepository = userLockRepository;
        this.passwordEncoder = passwordEncoder;
        this.emailSender = emailSender;
        this.executor = executor;
        this.resetPageUrl = frontendUrl.trim().replaceAll("/+$", "") + "/reset-password";
        this.tokenTtl = tokenTtl;
    }

    /**
     * Only queues the work: even the account lookup happens off the request
     * thread, so response time says nothing about whether the account exists.
     */
    public void requestReset(String email) {
        String normalized = email.trim().toLowerCase();
        executor.execute(() -> process(normalized));
    }

    private void process(String email) {
        try {
            tokenService.issue(email).ifPresent(this::sendLink);
            tokenService.deleteStaleTokens();
        } catch (Exception e) {
            // Type only: messages can contain the address or token hash.
            log.error("Password reset request failed: {}", e.getClass().getName());
        }
    }

    private void sendLink(IssuedToken issued) {
        // In the fragment, the token never reaches server logs or Referer headers.
        String link = resetPageUrl + "#token=" + issued.rawToken();
        try {
            emailSender.send(PasswordResetEmail.create(issued.email(), issued.displayName(), link, tokenTtl));
        } catch (Exception e) {
            // Mail errors can quote the recipient, so senders keep safe details in EmailDeliveryException.
            log.error("Password reset email for user {} failed: {}", issued.userId(), EmailSender.describe(e));
        }
    }

    @Transactional
    public void resetPassword(ResetPasswordRequest request) {
        if (request.newPassword().getBytes(StandardCharsets.UTF_8).length > BCRYPT_MAX_BYTES) {
            throw new InvalidRequestException(
                    "Password is too long. Accented letters and emoji count as more than one character.");
        }
        PasswordResetTokenEntity token = tokenRepository
                .findByTokenHash(PasswordResetTokenService.hash(request.token()))
                .orElseThrow(this::invalidLink);
        // User first, then tokens: the same lock order as issuing, so they cannot deadlock.
        UserEntity user = userLockRepository.lockById(token.getUserId())
                .orElseThrow(this::invalidLink);

        OffsetDateTime now = OffsetDateTime.now();
        if (tokenRepository.consume(token.getId(), now) != 1) {
            throw invalidLink();
        }
        tokenRepository.invalidateAllForUser(user.getId(), now);

        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        // Opening the emailed link proved ownership of the address.
        user.setEmailVerified(true);
        user.revokeSessions();
    }

    private InvalidRequestException invalidLink() {
        return new InvalidRequestException("This reset link is invalid or has expired. Request a new one.");
    }
}

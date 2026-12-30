package com.soham.expensetracker.service;

import com.soham.expensetracker.entity.PasswordResetTokenEntity;
import com.soham.expensetracker.entity.UserEntity;
import com.soham.expensetracker.repository.PasswordResetTokenRepository;
import com.soham.expensetracker.repository.UserLockRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;

/**
 * Issues reset tokens. Separate from {@link PasswordResetService} so the
 * transaction commits before that class sends the email.
 */
@Service
public class PasswordResetTokenService {

    static final Duration COOLDOWN = Duration.ofSeconds(60);
    static final int MAX_PER_HOUR = 5;
    private static final int TOKEN_BYTES = 32;

    private final UserLockRepository userLockRepository;
    private final PasswordResetTokenRepository tokenRepository;
    private final Duration tokenTtl;
    private final SecureRandom random = new SecureRandom();

    public PasswordResetTokenService(UserLockRepository userLockRepository,
                                     PasswordResetTokenRepository tokenRepository,
                                     @Value("${app.password-reset.token-ttl}") Duration tokenTtl) {
        this.userLockRepository = userLockRepository;
        this.tokenRepository = tokenRepository;
        this.tokenTtl = tokenTtl;
    }

    record IssuedToken(UUID userId, String email, String displayName, String rawToken) {
    }

    /** Empty when the account does not exist or is over its request limit. */
    @Transactional
    public Optional<IssuedToken> issue(String email) {
        // The row lock makes the limits hold for simultaneous requests too.
        UserEntity user = userLockRepository.lockByEmail(email).orElse(null);
        if (user == null) {
            return Optional.empty();
        }
        OffsetDateTime now = OffsetDateTime.now();
        if (tokenRepository.countByUserIdAndCreatedAtAfter(user.getId(), now.minus(COOLDOWN)) > 0
                || tokenRepository.countByUserIdAndCreatedAtAfter(user.getId(), now.minusHours(1)) >= MAX_PER_HOUR) {
            return Optional.empty();
        }

        tokenRepository.invalidateAllForUser(user.getId(), now);

        byte[] bytes = new byte[TOKEN_BYTES];
        random.nextBytes(bytes);
        String rawToken = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);

        PasswordResetTokenEntity token = new PasswordResetTokenEntity();
        token.setUserId(user.getId());
        token.setTokenHash(hash(rawToken));
        token.setExpiresAt(now.plus(tokenTtl));
        tokenRepository.save(token);

        return Optional.of(new IssuedToken(user.getId(), user.getEmail(), user.getDisplayName(), rawToken));
    }

    @Transactional
    public void deleteStaleTokens() {
        OffsetDateTime now = OffsetDateTime.now();
        tokenRepository.deleteStale(now.minusDays(1), now);
    }

    static String hash(String rawToken) {
        try {
            MessageDigest sha256 = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(sha256.digest(rawToken.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}

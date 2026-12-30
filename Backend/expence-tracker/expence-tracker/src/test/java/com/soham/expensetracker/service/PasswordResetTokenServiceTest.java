package com.soham.expensetracker.service;

import com.soham.expensetracker.entity.PasswordResetTokenEntity;
import com.soham.expensetracker.entity.UserEntity;
import com.soham.expensetracker.repository.PasswordResetTokenRepository;
import com.soham.expensetracker.repository.UserLockRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PasswordResetTokenServiceTest {

    private static final Duration TTL = Duration.ofMinutes(30);

    @Mock
    private UserLockRepository userLockRepository;
    @Mock
    private PasswordResetTokenRepository tokenRepository;

    private PasswordResetTokenService tokenService;
    private UserEntity user;

    @BeforeEach
    void setUp() {
        tokenService = new PasswordResetTokenService(userLockRepository, tokenRepository, TTL);
        user = new UserEntity();
        user.setId(UUID.randomUUID());
        user.setEmail("bob@example.com");
        user.setDisplayName("Bob");
    }

    @Test
    void issue_unknownEmail_returnsEmpty_andTouchesNoTokens() {
        when(userLockRepository.lockByEmail("ghost@example.com")).thenReturn(Optional.empty());

        assertThat(tokenService.issue("ghost@example.com")).isEmpty();

        verifyNoInteractions(tokenRepository);
    }

    @Test
    void issue_storesOnlyTheHash_afterInvalidatingOlderTokens() {
        when(userLockRepository.lockByEmail("bob@example.com")).thenReturn(Optional.of(user));
        givenRecentRequests(0, 4);

        var issued = tokenService.issue("bob@example.com").orElseThrow();

        // 32 bytes in unpadded base64url
        assertThat(issued.rawToken()).matches("[A-Za-z0-9_-]{43}");
        ArgumentCaptor<PasswordResetTokenEntity> captor = ArgumentCaptor.forClass(PasswordResetTokenEntity.class);
        InOrder order = inOrder(tokenRepository);
        order.verify(tokenRepository).invalidateAllForUser(eq(user.getId()), any());
        order.verify(tokenRepository).save(captor.capture());
        PasswordResetTokenEntity saved = captor.getValue();
        assertThat(saved.getUserId()).isEqualTo(user.getId());
        assertThat(saved.getTokenHash())
                .matches("[0-9a-f]{64}")
                .isEqualTo(PasswordResetTokenService.hash(issued.rawToken()));
        assertThat(saved.getExpiresAt())
                .isBetween(OffsetDateTime.now().plus(TTL).minusMinutes(1), OffsetDateTime.now().plus(TTL));
    }

    @Test
    void issue_withinCooldown_returnsEmpty_andKeepsTheExistingToken() {
        when(userLockRepository.lockByEmail("bob@example.com")).thenReturn(Optional.of(user));
        givenRecentRequests(1);

        assertThat(tokenService.issue("bob@example.com")).isEmpty();

        verifyNothingIssued();
    }

    @Test
    void issue_overHourlyCap_returnsEmpty() {
        when(userLockRepository.lockByEmail("bob@example.com")).thenReturn(Optional.of(user));
        givenRecentRequests(0, 5);

        assertThat(tokenService.issue("bob@example.com")).isEmpty();

        verifyNothingIssued();
        ArgumentCaptor<OffsetDateTime> since = ArgumentCaptor.forClass(OffsetDateTime.class);
        verify(tokenRepository, times(2))
                .countByUserIdAndCreatedAtAfter(eq(user.getId()), since.capture());
        assertThat(Duration.between(since.getAllValues().get(1), since.getAllValues().get(0)))
                .isEqualTo(Duration.ofMinutes(59));
    }

    @Test
    void hash_isSha256Hex() {
        assertThat(PasswordResetTokenService.hash("abc"))
                .isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
    }

    /** Counts returned for the 60 second window, then the one hour window. */
    private void givenRecentRequests(long first, Long... next) {
        when(tokenRepository.countByUserIdAndCreatedAtAfter(eq(user.getId()), any())).thenReturn(first, next);
    }

    private void givenRecentRequests(long lastMinute, long lastHour) {
        givenRecentRequests(lastMinute, new Long[]{lastHour});
    }

    private void verifyNothingIssued() {
        verify(tokenRepository, never()).invalidateAllForUser(any(), any());
        verify(tokenRepository, never()).save(any());
    }
}

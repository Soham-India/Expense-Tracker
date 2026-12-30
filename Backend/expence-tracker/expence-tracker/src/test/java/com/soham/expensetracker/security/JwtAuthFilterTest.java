package com.soham.expensetracker.security;

import com.soham.expensetracker.repository.UserRepository;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.CannotCreateTransactionException;
import tools.jackson.databind.ObjectMapper;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class JwtAuthFilterTest {

    private final UUID userId = UUID.randomUUID();
    private final JwtService jwt = mock(JwtService.class);
    private final UserRepository users = mock(UserRepository.class);
    private final FilterChain chain = mock(FilterChain.class);
    private final MockHttpServletResponse response = new MockHttpServletResponse();

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void databaseOutage_is503_soTheBrowserKeepsTheSession() throws Exception {
        when(users.findTokenVersionById(userId)).thenThrow(new CannotCreateTransactionException("down"));
        run();
        assertThat(response.getStatus()).isEqualTo(503);
        verifyNoInteractions(chain);
    }

    @Test
    void revokedToken_continuesWithoutAUser() throws Exception {
        when(users.findTokenVersionById(userId)).thenReturn(Optional.of(2));
        run();
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        verify(chain).doFilter(any(), any());
    }

    @Test
    void healthProbe_neverChecksTheSession_evenWithAToken() throws Exception {
        var request = new MockHttpServletRequest("GET", "/api/health");
        request.addHeader("Authorization", "Bearer t");
        new JwtAuthFilter(jwt, users, new ObjectMapper()).doFilter(request, response, chain);
        verifyNoInteractions(users);
        verify(chain).doFilter(any(), any());
    }

    private void run() throws Exception {
        when(jwt.parseToken("t")).thenReturn(new JwtService.ParsedToken(userId, "a@b.c", 1));
        var request = new MockHttpServletRequest("GET", "/api/actual/accounts");
        request.addHeader("Authorization", "Bearer t");
        new JwtAuthFilter(jwt, users, new ObjectMapper()).doFilter(request, response, chain);
    }
}

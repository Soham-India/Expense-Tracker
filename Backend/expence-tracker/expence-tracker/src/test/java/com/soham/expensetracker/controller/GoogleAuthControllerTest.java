package com.soham.expensetracker.controller;

import com.soham.expensetracker.dto.GoogleAuthResponse;
import com.soham.expensetracker.exception.GlobalExceptionHandler;
import com.soham.expensetracker.exception.GoogleSignInUnavailableException;
import com.soham.expensetracker.exception.InvalidCredentialsException;
import com.soham.expensetracker.security.GoogleIdentity;
import com.soham.expensetracker.security.GoogleTokenVerifier;
import com.soham.expensetracker.service.AuthService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class GoogleAuthControllerTest {

    @Mock
    private GoogleTokenVerifier googleTokenVerifier;
    @Mock
    private AuthService authService;

    @InjectMocks
    private GoogleAuthController controller;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void login_returnsTokenAndPasswordRemovedFlag() throws Exception {
        GoogleIdentity identity = new GoogleIdentity("sub-1", "alice@example.com", "Alice");
        when(googleTokenVerifier.verify("id-token")).thenReturn(identity);
        when(authService.loginWithGoogle(identity))
                .thenReturn(new GoogleAuthResponse("jwt-token", "Bearer", 3_600_000L, null, true));

        postCredential("id-token")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").value("jwt-token"))
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresInMs").value(3_600_000))
                .andExpect(jsonPath("$.passwordRemoved").value(true));
    }

    @Test
    void login_blankOrOversizedCredential_isBadRequest() throws Exception {
        postCredential(" ")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.credential").exists());
        postCredential("x".repeat(4097)).andExpect(status().isBadRequest());

        verifyNoInteractions(googleTokenVerifier, authService);
    }

    @Test
    void login_invalidToken_isUnauthorized() throws Exception {
        when(googleTokenVerifier.verify("bad")).thenThrow(new InvalidCredentialsException("Invalid Google credential"));

        postCredential("bad")
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid Google credential"));
    }

    @Test
    void login_notConfigured_isServiceUnavailable() throws Exception {
        when(googleTokenVerifier.verify("id-token"))
                .thenThrow(new GoogleSignInUnavailableException("Google sign-in is not configured"));

        postCredential("id-token")
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.message").value("Google sign-in is not configured"));
    }

    private ResultActions postCredential(String credential) throws Exception {
        return mockMvc.perform(post("/api/auth/google")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"credential\":\"" + credential + "\"}"));
    }
}

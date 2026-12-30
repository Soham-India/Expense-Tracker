package com.soham.expensetracker.controller;

import com.soham.expensetracker.dto.GoogleAuthResponse;
import com.soham.expensetracker.dto.GoogleLoginRequest;
import com.soham.expensetracker.security.GoogleIdentity;
import com.soham.expensetracker.security.GoogleTokenVerifier;
import com.soham.expensetracker.service.AuthService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth/google")
@RequiredArgsConstructor
public class GoogleAuthController {

    private final GoogleTokenVerifier googleTokenVerifier;
    private final AuthService authService;

    @PostMapping
    public GoogleAuthResponse login(@Valid @RequestBody GoogleLoginRequest request) {
        // Verified here so no database transaction is held while Google's keys are fetched.
        GoogleIdentity identity = googleTokenVerifier.verify(request.credential());
        return request.timezone() == null
                ? authService.loginWithGoogle(identity)
                : authService.loginWithGoogle(identity, request.timezone());
    }
}

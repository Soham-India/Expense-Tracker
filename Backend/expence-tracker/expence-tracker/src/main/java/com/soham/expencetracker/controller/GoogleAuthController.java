package com.soham.expencetracker.controller;

import com.soham.expencetracker.dto.GoogleAuthResponse;
import com.soham.expencetracker.dto.GoogleLoginRequest;
import com.soham.expencetracker.security.GoogleIdentity;
import com.soham.expencetracker.security.GoogleTokenVerifier;
import com.soham.expencetracker.service.AuthService;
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
        return authService.loginWithGoogle(identity);
    }
}

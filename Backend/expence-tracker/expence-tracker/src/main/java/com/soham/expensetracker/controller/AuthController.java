package com.soham.expensetracker.controller;

import com.soham.expensetracker.dto.AuthResponse;
import com.soham.expensetracker.dto.LoginRequest;
import com.soham.expensetracker.dto.RegisterRequest;
import com.soham.expensetracker.dto.UpdateTimezoneRequest;
import com.soham.expensetracker.dto.UserResponse;
import com.soham.expensetracker.security.AuthenticatedUser;
import com.soham.expensetracker.service.AccountLifecycleService;
import com.soham.expensetracker.service.AuthService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;
    private final AccountLifecycleService accountLifecycleService;

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public AuthResponse register(@Valid @RequestBody RegisterRequest request) {
        return authService.register(request);
    }

    @PostMapping("/login")
    public AuthResponse login(@Valid @RequestBody LoginRequest request) {
        return authService.login(request);
    }

    @GetMapping("/me")
    public UserResponse me(@AuthenticationPrincipal AuthenticatedUser principal) {
        return authService.getCurrentUser(principal.id());
    }

    @PutMapping("/me/timezone")
    public UserResponse updateTimezone(@AuthenticationPrincipal AuthenticatedUser principal,
                                       @Valid @RequestBody UpdateTimezoneRequest request) {
        return authService.updateTimezone(principal.id(), request.timezone());
    }

    @DeleteMapping("/me")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteMe(@AuthenticationPrincipal AuthenticatedUser principal) {
        accountLifecycleService.deleteAccount(principal.id());
    }
}

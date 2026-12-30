package com.soham.expensetracker.service;

import com.soham.expensetracker.dto.AuthResponse;
import com.soham.expensetracker.dto.GoogleAuthResponse;
import com.soham.expensetracker.dto.LoginRequest;
import com.soham.expensetracker.dto.RegisterRequest;
import com.soham.expensetracker.dto.UserResponse;
import com.soham.expensetracker.entity.PersonEntity;
import com.soham.expensetracker.entity.UserEntity;
import com.soham.expensetracker.exception.DuplicateResourceException;
import com.soham.expensetracker.exception.InvalidCredentialsException;
import com.soham.expensetracker.exception.ResourceNotFoundException;
import com.soham.expensetracker.repository.PersonRepository;
import com.soham.expensetracker.repository.UserLockRepository;
import com.soham.expensetracker.repository.UserRepository;
import com.soham.expensetracker.security.GoogleIdentity;
import com.soham.expensetracker.security.JwtService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AuthService {

    private static final int MIN_NAME_LENGTH = 2;
    private static final int MAX_NAME_LENGTH = 120;

    private final UserRepository userRepository;
    private final UserLockRepository userLockRepository;
    private final PersonRepository personRepository;
    private final CategoryService categoryService;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        String email = normalizeEmail(request.email());
        if (userRepository.existsByEmail(email)) {
            throw new DuplicateResourceException("An account with this email already exists");
        }

        UserEntity user = new UserEntity();
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setDisplayName(request.displayName().trim());
        user.setTimezone(UserTimeService.normalizeTimezone(request.timezone()));

        return buildAuthResponse(createAccount(user));
    }

    @Transactional(readOnly = true)
    public AuthResponse login(LoginRequest request) {
        UserEntity user = userRepository.findByEmail(normalizeEmail(request.email()))
                .orElseThrow(() -> new InvalidCredentialsException("Invalid email or password"));
        if (user.getPasswordHash() == null
                || !passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            throw new InvalidCredentialsException("Invalid email or password");
        }
        return buildAuthResponse(user);
    }

    /** Signs in with an already verified Google identity, linking or creating the account if needed. */
    @Transactional
    public GoogleAuthResponse loginWithGoogle(GoogleIdentity identity) {
        return loginWithGoogle(identity, null);
    }

    /** Signs in with an already verified Google identity, setting timezone when creating a new account. */
    @Transactional
    public GoogleAuthResponse loginWithGoogle(GoogleIdentity identity, String timezone) {
        Optional<UserEntity> linked = userRepository.findByGoogleSub(identity.sub());
        if (linked.isPresent()) {
            return GoogleAuthResponse.from(buildAuthResponse(linked.get()), false);
        }

        String email = normalizeEmail(identity.email());
        // Locked so linking and a simultaneous password reset cannot overwrite each other.
        Optional<UserEntity> existing = userLockRepository.lockByEmail(email);
        if (existing.isPresent()) {
            UserEntity user = existing.get();
            boolean passwordRemoved = linkGoogle(user, identity.sub());
            return GoogleAuthResponse.from(buildAuthResponse(user), passwordRemoved);
        }

        UserEntity user = new UserEntity();
        user.setEmail(email);
        user.setGoogleSub(identity.sub());
        user.setEmailVerified(true);
        user.setDisplayName(displayNameFor(identity.name(), email));
        user.setTimezone(UserTimeService.normalizeTimezone(timezone));
        return GoogleAuthResponse.from(buildAuthResponse(createAccount(user)), false);
    }

    @Transactional(readOnly = true)
    public UserResponse getCurrentUser(UUID userId) {
        return userRepository.findById(userId)
                .map(UserResponse::from)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
    }

    @Transactional
    public UserResponse updateTimezone(UUID userId, String rawTimezone) {
        UserEntity user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        user.setTimezone(UserTimeService.normalizeTimezone(rawTimezone));
        userRepository.flush();
        return UserResponse.from(user);
    }

    /**
     * Saves a new user and creates their self Person row (is_self = true,
     * required before any Split feature is used) in the caller's
     * transaction — satisfying the one-self-per-user partial unique index.
     */
    private UserEntity createAccount(UserEntity newUser) {
        UserEntity user = userRepository.save(newUser);

        PersonEntity self = new PersonEntity();
        self.setUser(user);
        self.setName(user.getDisplayName());
        self.setSelf(true);
        personRepository.save(self);

        categoryService.seedDefaults(user);
        return user;
    }

    /** Returns true if the account's existing password was removed. */
    private boolean linkGoogle(UserEntity user, String googleSub) {
        if (user.getGoogleSub() != null) {
            throw new DuplicateResourceException("This email is already linked to a different Google account");
        }
        user.setGoogleSub(googleSub);
        if (user.isEmailVerified()) {
            return false;
        }
        // Whoever registered this address never proved owning it. Keeping their password
        // or sessions would let them into the real owner's account (pre-hijacking).
        boolean hadPassword = user.getPasswordHash() != null;
        user.setPasswordHash(null);
        user.revokeSessions();
        user.setEmailVerified(true);
        return hadPassword;
    }

    private String displayNameFor(String googleName, String email) {
        String name = googleName == null ? "" : googleName.trim();
        if (name.length() < MIN_NAME_LENGTH) {
            name = email.split("@", 2)[0];
        }
        if (name.length() < MIN_NAME_LENGTH) {
            name = email;
        }
        if (name.length() <= MAX_NAME_LENGTH) {
            return name;
        }
        // Never cut an emoji in half: PostgreSQL rejects a lone surrogate.
        int end = Character.isHighSurrogate(name.charAt(MAX_NAME_LENGTH - 1))
                ? MAX_NAME_LENGTH - 1 : MAX_NAME_LENGTH;
        return name.substring(0, end).trim();
    }

    private AuthResponse buildAuthResponse(UserEntity user) {
        String token = jwtService.generateToken(user.getId(), user.getEmail(), user.getTokenVersion());
        return new AuthResponse(token, "Bearer", jwtService.expirationMs(), UserResponse.from(user));
    }

    private String normalizeEmail(String email) {
        return email.trim().toLowerCase();
    }
}

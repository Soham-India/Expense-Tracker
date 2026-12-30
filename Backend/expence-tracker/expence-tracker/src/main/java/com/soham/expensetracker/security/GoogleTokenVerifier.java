package com.soham.expensetracker.security;

import com.soham.expensetracker.exception.GoogleSignInUnavailableException;
import com.soham.expensetracker.exception.InvalidCredentialsException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestOperations;
import org.springframework.web.client.RestTemplate;

import java.time.Duration;
import java.util.Set;

/**
 * Verifies Google ID tokens. The decoder is deliberately not a bean: these
 * tokens are only ever exchanged for our own JWT, never accepted as one.
 */
@Slf4j
@Component
public class GoogleTokenVerifier {

    private static final String JWK_SET_URI = "https://www.googleapis.com/oauth2/v3/certs";
    private static final Set<String> ISSUERS =
            Set.of("accounts.google.com", "https://accounts.google.com");
    private static final Duration HTTP_TIMEOUT = Duration.ofSeconds(5);

    private final String clientId;
    private final NimbusJwtDecoder decoder;

    @Autowired
    public GoogleTokenVerifier(@Value("${app.google.client-id:}") String clientId) {
        this(clientId, googleDecoder(httpClient()));
    }

    GoogleTokenVerifier(String clientId, NimbusJwtDecoder decoder) {
        this.clientId = clientId.trim();
        this.decoder = decoder;
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                new JwtTimestampValidator(), this::validateClaims));
    }

    /** Keys are fetched on first use, so this needs no network. */
    static NimbusJwtDecoder googleDecoder(RestOperations http) {
        return NimbusJwtDecoder.withJwkSetUri(JWK_SET_URI)
                .jwsAlgorithm(SignatureAlgorithm.RS256)
                .restOperations(http)
                .build();
    }

    public GoogleIdentity verify(String credential) {
        if (clientId.isEmpty()) {
            throw new GoogleSignInUnavailableException("Google sign-in is not configured");
        }
        try {
            Jwt jwt = decoder.decode(credential);
            return new GoogleIdentity(
                    jwt.getSubject(), jwt.getClaimAsString("email"), jwt.getClaimAsString("name"));
        } catch (BadJwtException e) {
            throw new InvalidCredentialsException("Invalid Google credential");
        } catch (JwtException e) {
            // Anything other than BadJwtException means the keys were unavailable, not a bad token.
            log.warn("Could not verify Google credential: {}", e.getMessage());
            throw new GoogleSignInUnavailableException(
                    "Google sign-in is temporarily unavailable. Please try again.");
        }
    }

    private OAuth2TokenValidatorResult validateClaims(Jwt jwt) {
        // Not jwt.getIssuer(): it requires a URL, and Google may send a bare host name.
        boolean valid = ISSUERS.contains(String.valueOf(jwt.getClaimAsString("iss")))
                && jwt.getAudience() != null && jwt.getAudience().contains(clientId)
                && jwt.getExpiresAt() != null
                && "true".equals(jwt.getClaimAsString("email_verified"))
                && StringUtils.hasText(jwt.getSubject())
                && StringUtils.hasText(jwt.getClaimAsString("email"));
        return valid
                ? OAuth2TokenValidatorResult.success()
                : OAuth2TokenValidatorResult.failure(
                        new OAuth2Error("invalid_token", "Unacceptable Google ID token claims", null));
    }

    private static RestOperations httpClient() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(HTTP_TIMEOUT);
        factory.setReadTimeout(HTTP_TIMEOUT);
        return new RestTemplate(factory);
    }
}

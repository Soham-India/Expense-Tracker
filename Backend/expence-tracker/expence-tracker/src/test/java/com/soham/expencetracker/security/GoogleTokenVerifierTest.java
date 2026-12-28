package com.soham.expencetracker.security;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.soham.expencetracker.exception.GoogleSignInUnavailableException;
import com.soham.expencetracker.exception.InvalidCredentialsException;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.http.HttpStatus;
import org.springframework.http.RequestEntity;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestOperations;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.Date;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class GoogleTokenVerifierTest {

    private static final String CLIENT_ID = "client-1.apps.googleusercontent.com";

    private static KeyPair googleKey;
    private static KeyPair otherKey;

    private final GoogleTokenVerifier verifier = new GoogleTokenVerifier(CLIENT_ID, localDecoder());

    @BeforeAll
    static void generateKeys() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        googleKey = generator.generateKeyPair();
        otherKey = generator.generateKeyPair();
    }

    @ParameterizedTest
    @ValueSource(strings = {"accounts.google.com", "https://accounts.google.com"})
    void verify_validToken_returnsIdentity(String issuer) throws Exception {
        GoogleIdentity identity = verifier.verify(token(googleKey, claims -> claims.issuer(issuer)));

        assertThat(identity).isEqualTo(new GoogleIdentity("sub-1", "alice@example.com", "Alice"));
    }

    @Test
    void verify_missingName_isAccepted() throws Exception {
        assertThat(verifier.verify(token(googleKey, claims -> claims.claim("name", null))).name()).isNull();
    }

    @Test
    void verify_wrongAudience_isRejected() throws Exception {
        assertRejected(token(googleKey, claims -> claims.audience("another-client")));
    }

    @Test
    void verify_missingAudience_isRejected() throws Exception {
        assertRejected(token(googleKey, claims -> claims.audience((String) null)));
    }

    @Test
    void verify_wrongIssuer_isRejected() throws Exception {
        assertRejected(token(googleKey, claims -> claims.issuer("https://evil.example.com")));
    }

    @Test
    void verify_missingIssuer_isRejected() throws Exception {
        assertRejected(token(googleKey, claims -> claims.issuer(null)));
    }

    @Test
    void verify_expiredToken_isRejected() throws Exception {
        Instant now = Instant.now();
        assertRejected(token(googleKey, claims -> claims
                .issueTime(Date.from(now.minusSeconds(7200)))
                .expirationTime(Date.from(now.minusSeconds(3600)))));
    }

    @Test
    void verify_missingExpiry_isRejected() throws Exception {
        assertRejected(token(googleKey, claims -> claims.expirationTime(null)));
    }

    @Test
    void verify_unverifiedEmail_isRejected() throws Exception {
        assertRejected(token(googleKey, claims -> claims.claim("email_verified", false)));
        assertRejected(token(googleKey, claims -> claims.claim("email_verified", null)));
    }

    @Test
    void verify_missingSubOrEmail_isRejected() throws Exception {
        assertRejected(token(googleKey, claims -> claims.subject(null)));
        assertRejected(token(googleKey, claims -> claims.claim("email", null)));
    }

    @Test
    void verify_wrongSigningKey_isRejected() throws Exception {
        assertRejected(token(otherKey, claims -> { }));
    }

    @Test
    void verify_garbage_isRejected() {
        assertRejected("not-a-jwt");
    }

    @Test
    void verify_keysUnreachable_isUnavailable_notUnauthorized() throws Exception {
        RestOperations http = mock(RestOperations.class);
        when(http.exchange(any(RequestEntity.class), eq(String.class)))
                .thenThrow(new ResourceAccessException("offline"));
        GoogleTokenVerifier offline =
                new GoogleTokenVerifier(CLIENT_ID, GoogleTokenVerifier.googleDecoder(http));
        String token = token(googleKey, claims -> { });

        assertThatThrownBy(() -> offline.verify(token))
                .isInstanceOfSatisfying(GoogleSignInUnavailableException.class, e ->
                        assertThat(e.getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE))
                .hasMessageContaining("temporarily unavailable");
    }

    @Test
    void blankClientId_startsWithoutExposingADecoder_andReportsNotConfigured() {
        new ApplicationContextRunner()
                .withPropertyValues("app.google.client-id=")
                .withBean(GoogleTokenVerifier.class)
                .run(context -> {
                    assertThat(context).hasNotFailed().doesNotHaveBean(JwtDecoder.class);
                    assertThatThrownBy(() -> context.getBean(GoogleTokenVerifier.class).verify("anything"))
                            .isInstanceOf(GoogleSignInUnavailableException.class)
                            .hasMessage("Google sign-in is not configured");
                });
    }

    private void assertRejected(String token) {
        assertThatThrownBy(() -> verifier.verify(token))
                .isInstanceOf(InvalidCredentialsException.class)
                .hasMessage("Invalid Google credential");
    }

    private static NimbusJwtDecoder localDecoder() {
        return NimbusJwtDecoder.withPublicKey((RSAPublicKey) googleKey.getPublic()).build();
    }

    private static String token(KeyPair key, Consumer<JWTClaimsSet.Builder> customizer) throws Exception {
        Instant now = Instant.now();
        JWTClaimsSet.Builder claims = new JWTClaimsSet.Builder()
                .issuer("https://accounts.google.com")
                .audience(CLIENT_ID)
                .subject("sub-1")
                .claim("email", "alice@example.com")
                .claim("email_verified", true)
                .claim("name", "Alice")
                .issueTime(Date.from(now))
                .expirationTime(Date.from(now.plusSeconds(3600)));
        customizer.accept(claims);
        SignedJWT jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.RS256), claims.build());
        jwt.sign(new RSASSASigner(key.getPrivate()));
        return jwt.serialize();
    }
}

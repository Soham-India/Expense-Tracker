package com.soham.expensetracker.config;

import com.soham.expensetracker.exception.ErrorResponse;
import com.soham.expensetracker.security.AuthenticatedUser;
import com.soham.expensetracker.service.IdempotencyService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.ContentCachingResponseWrapper;
import tools.jackson.databind.ObjectMapper;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/**
 * Deduplicates authenticated POST create/action requests that carry an
 * {@code Idempotency-Key} header (E5). Registered inside SecurityFilterChain
 * after {@code JwtAuthFilter} so it executes once per request with an
 * authenticated principal.
 */
@Slf4j
@RequiredArgsConstructor
public class IdempotencyFilter extends OncePerRequestFilter {

    public static final String HEADER = "Idempotency-Key";
    private static final int MAX_KEY_LENGTH = 128;
    private static final String IN_PROGRESS = "A request with this Idempotency-Key is already in progress";

    private final IdempotencyService idempotencyService;
    private final ObjectMapper objectMapper;

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        if (!HttpMethod.POST.matches(request.getMethod())) {
            filterChain.doFilter(request, response);
            return;
        }

        String rawKey = request.getHeader(HEADER);
        if (rawKey == null || rawKey.isBlank()) {
            filterChain.doFilter(request, response);
            return;
        }

        String uri = request.getRequestURI();
        if (uri.startsWith("/api/auth/") || uri.startsWith("/api/health")) {
            filterChain.doFilter(request, response);
            return;
        }

        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof AuthenticatedUser user)) {
            filterChain.doFilter(request, response);
            return;
        }

        String key = rawKey.trim();
        if (key.length() > MAX_KEY_LENGTH) {
            writeJsonError(response, HttpStatus.BAD_REQUEST,
                    HEADER + " must be at most " + MAX_KEY_LENGTH + " characters");
            return;
        }

        CachedBodyRequestWrapper wrappedRequest = new CachedBodyRequestWrapper(request);
        String requestTarget = uri + (request.getQueryString() != null ? "?" + request.getQueryString() : "");
        String requestHash = IdempotencyService.hashRequest(
                request.getMethod(), requestTarget, wrappedRequest.getCachedBody());

        ContentCachingResponseWrapper wrappedResponse = new ContentCachingResponseWrapper(response);
        IdempotencyService.Result result;
        try {
            result = idempotencyService.executeOnce(user.id(), key, request.getMethod(), uri, requestHash, () -> {
                try {
                    filterChain.doFilter(wrappedRequest, wrappedResponse);
                } catch (IOException | ServletException e) {
                    throw new IllegalStateException("Request failed", e);
                }
                return new IdempotencyService.Captured(wrappedResponse.getStatus(),
                        new String(wrappedResponse.getContentAsByteArray(), StandardCharsets.UTF_8));
            });
        } catch (IdempotencyService.KeyInProgressException e) {
            writeJsonError(response, HttpStatus.CONFLICT, IN_PROGRESS);
            return;
        } catch (OptimisticLockingFailureException | DataIntegrityViolationException e) {
            writeJsonError(response, HttpStatus.CONFLICT, "Request conflicts with existing data");
            return;
        } catch (RuntimeException e) {
            // Rolled back, so nothing was saved. Answer here: letting it escape reaches the
            // error dispatch without a user and would look like an expired session (401).
            log.error("Request with {} failed on {}", HEADER, uri, e);
            writeJsonError(response, HttpStatus.INTERNAL_SERVER_ERROR, "Unexpected server error");
            return;
        }

        switch (result.status()) {
            case EXECUTED -> {
                wrappedResponse.copyBodyToResponse();
                idempotencyService.purgeExpired();
            }
            case REPLAY -> {
                response.setStatus(result.responseStatus());
                response.setHeader("Idempotency-Replayed", "true");
                if (result.responseBody() != null && !result.responseBody().isEmpty()) {
                    response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                    response.setCharacterEncoding(StandardCharsets.UTF_8.name());
                    response.getWriter().write(result.responseBody());
                }
            }
            case PAYLOAD_CONFLICT -> writeJsonError(response, HttpStatus.CONFLICT,
                    "Idempotency-Key was already used with a different request payload");
            case IN_PROGRESS -> writeJsonError(response, HttpStatus.CONFLICT, IN_PROGRESS);
        }
    }

    /** Uses the stream: the discarded response may already have opened it. */
    private void writeJsonError(HttpServletResponse response, HttpStatus status, String message)
            throws IOException {
        response.resetBuffer();
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getOutputStream().write(
                objectMapper.writeValueAsBytes(ErrorResponse.of(status.value(), message)));
    }

    private static final class CachedBodyRequestWrapper extends HttpServletRequestWrapper {

        private final byte[] body;

        CachedBodyRequestWrapper(HttpServletRequest request) throws IOException {
            super(request);
            this.body = request.getInputStream().readAllBytes();
        }

        byte[] getCachedBody() {
            return body;
        }

        @Override
        public ServletInputStream getInputStream() {
            ByteArrayInputStream stream = new ByteArrayInputStream(body);
            return new ServletInputStream() {
                @Override
                public boolean isFinished() {
                    return stream.available() == 0;
                }

                @Override
                public boolean isReady() {
                    return true;
                }

                @Override
                public void setReadListener(ReadListener listener) {
                    // Synchronous request body wrapper
                }

                @Override
                public int read() {
                    return stream.read();
                }
            };
        }

        @Override
        public BufferedReader getReader() {
            return new BufferedReader(new InputStreamReader(getInputStream(), StandardCharsets.UTF_8));
        }
    }
}

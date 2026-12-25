package io.github.thanhlong1512.feastround.platform.security;

import io.github.thanhlong1512.feastround.platform.error.AuthErrors;
import io.github.thanhlong1512.feastround.platform.error.ErrorCode;
import io.github.thanhlong1512.feastround.platform.error.FeastRoundException;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationServiceException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.server.resource.web.BearerTokenAuthenticationEntryPoint;
import org.springframework.security.oauth2.server.resource.web.access.BearerTokenAccessDeniedHandler;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.web.servlet.HandlerExceptionResolver;

/**
 * Answers 401 and 403 like every other error: problem details with {@code FR-AUTH-001} or {@code FR-AUTH-002},
 * written by the service's exception handler. The {@code WWW-Authenticate} header still follows RFC 6750. The
 * detail never says why a token was refused, so that a caller cannot probe the checks.
 *
 * <p>When the token cannot be checked at all, because Keycloak does not answer, the answer is 503
 * {@code FR-AUTH-003} with {@code Retry-After}: the token may well be valid, and the fault is ours.
 */
final class ProblemDetailsAuthHandlers
        implements AuthenticationEntryPoint, AccessDeniedHandler, AuthenticationFailureHandler {

    static final String RETRY_AFTER_SECONDS = "10";

    private static final Logger LOG = LoggerFactory.getLogger(ProblemDetailsAuthHandlers.class);

    private final AuthenticationEntryPoint bearerEntryPoint = new BearerTokenAuthenticationEntryPoint();
    private final AccessDeniedHandler bearerAccessDenied = new BearerTokenAccessDeniedHandler();
    private final HandlerExceptionResolver resolver;

    ProblemDetailsAuthHandlers(HandlerExceptionResolver resolver) {
        this.resolver = resolver;
    }

    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response, AuthenticationException ex)
            throws IOException, ServletException {
        bearerEntryPoint.commence(request, response, ex);
        write(request, response, AuthErrors.AUTH_UNAUTHENTICATED, "A valid access token is required.");
    }

    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response, AccessDeniedException ex)
            throws IOException, ServletException {
        bearerAccessDenied.handle(request, response, ex);
        write(request, response, AuthErrors.AUTH_FORBIDDEN, "Your account is not allowed to do this.");
    }

    /** Failures of the bearer token filter: an invalid token is 401, an unreachable Keycloak 503. */
    @Override
    public void onAuthenticationFailure(
            HttpServletRequest request, HttpServletResponse response, AuthenticationException ex)
            throws IOException, ServletException {
        if (ex instanceof AuthenticationServiceException) {
            LOG.warn("Could not check a token: {}", ex.getMessage());
            response.setHeader("Retry-After", RETRY_AFTER_SECONDS);
            write(
                    request,
                    response,
                    AuthErrors.AUTH_PROVIDER_UNAVAILABLE,
                    "Sign-in cannot be checked right now. Try again shortly.");
            return;
        }
        commence(request, response, ex);
    }

    private void write(HttpServletRequest request, HttpServletResponse response, ErrorCode error, String detail)
            throws IOException {
        FeastRoundException problem = new FeastRoundException(error, detail);
        if (resolver.resolveException(request, response, null, problem) == null) {
            response.sendError(error.status().value());
        }
    }
}

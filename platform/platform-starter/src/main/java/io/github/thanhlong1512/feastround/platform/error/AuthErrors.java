package io.github.thanhlong1512.feastround.platform.error;

import org.springframework.http.HttpStatus;

/** Errors about who is calling: no valid token, a token that does not allow the action, or no way to check it. */
public final class AuthErrors {

    /** No token, or a token that is expired, badly signed, meant for someone else or carries broken claims. */
    public static final ErrorCode AUTH_UNAUTHENTICATED =
            new ErrorCode("FR-AUTH-001", HttpStatus.UNAUTHORIZED, "Authentication required");

    /** A valid token whose roles or tenant do not allow the action. */
    public static final ErrorCode AUTH_FORBIDDEN = new ErrorCode("FR-AUTH-002", HttpStatus.FORBIDDEN, "Access denied");

    /** The token could not be checked because Keycloak did not answer; the caller may retry. */
    public static final ErrorCode AUTH_PROVIDER_UNAVAILABLE =
            new ErrorCode("FR-AUTH-003", HttpStatus.SERVICE_UNAVAILABLE, "Identity provider unavailable");

    private AuthErrors() {}
}

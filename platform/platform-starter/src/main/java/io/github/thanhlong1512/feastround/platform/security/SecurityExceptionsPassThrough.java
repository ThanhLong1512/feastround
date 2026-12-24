package io.github.thanhlong1512.feastround.platform.security;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Lets a security exception thrown inside a controller (for example by {@code @PreAuthorize}) leave Spring MVC, so
 * that Spring Security answers it with 401 or 403. Without this, the catch-all handler of the starter would turn it
 * into a 500. Rethrowing the exception from an {@code @ExceptionHandler} is the documented way to let it propagate.
 */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
class SecurityExceptionsPassThrough {

    @ExceptionHandler({AccessDeniedException.class, AuthenticationException.class})
    void rethrow(RuntimeException ex) {
        throw ex;
    }
}

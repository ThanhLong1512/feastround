package io.github.thanhlong1512.feastround.platform.error;

import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Turns every error into an RFC 9457 problem details response with two extra members: {@code code}, a FeastRound
 * {@link ErrorCode}, and {@code traceId} when tracing is active. Validation errors also list the invalid fields.
 * Unexpected errors are logged in full and answered with a generic message, never a stack trace.
 */
@RestControllerAdvice
public class ProblemDetailsHandler extends ResponseEntityExceptionHandler {

    private static final Logger LOG = LoggerFactory.getLogger(ProblemDetailsHandler.class);

    @ExceptionHandler(FeastRoundException.class)
    public ResponseEntity<Object> handleFeastRound(FeastRoundException ex, WebRequest request) {
        ErrorCode error = ex.errorCode();
        ProblemDetail body = ProblemDetail.forStatusAndDetail(error.status(), ex.getMessage());
        body.setTitle(error.title());
        return complete(body, error, new HttpHeaders(), request);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Object> handleUnexpected(Exception ex, WebRequest request) {
        LOG.error("Unexpected error", ex);
        ErrorCode error = CommonErrors.INTERNAL_ERROR;
        ProblemDetail body =
                ProblemDetail.forStatusAndDetail(error.status(), "An unexpected error occurred. Try again later.");
        body.setTitle(error.title());
        return complete(body, error, new HttpHeaders(), request);
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        ErrorCode error = CommonErrors.VALIDATION_FAILED;
        ProblemDetail body = ProblemDetail.forStatusAndDetail(error.status(), "One or more fields are invalid.");
        body.setTitle(error.title());
        List<Map<String, String>> errors = ex.getBindingResult().getFieldErrors().stream()
                .map(field -> Map.of(
                        "field", field.getField(),
                        "message", String.valueOf(field.getDefaultMessage())))
                .toList();
        body.setProperty("errors", errors);
        return complete(body, error, headers, request);
    }

    /** Errors that Spring MVC raises itself (404, 405, unreadable body, …) end here. */
    @Override
    protected ResponseEntity<Object> createResponseEntity(
            @Nullable Object body, HttpHeaders headers, HttpStatusCode statusCode, WebRequest request) {
        if (body instanceof ProblemDetail problem && !hasCode(problem)) {
            return complete(problem, CommonErrors.forStatus(statusCode.value()), headers, request);
        }
        return super.createResponseEntity(body, headers, statusCode, request);
    }

    private static boolean hasCode(ProblemDetail problem) {
        Map<String, Object> properties = problem.getProperties();
        return properties != null && properties.containsKey("code");
    }

    private ResponseEntity<Object> complete(
            ProblemDetail body, ErrorCode error, HttpHeaders headers, WebRequest request) {
        body.setProperty("code", error.code());
        String traceId = MDC.get("traceId");
        if (traceId != null) {
            body.setProperty("traceId", traceId);
        }
        if (request instanceof ServletWebRequest servlet) {
            HttpServletRequest http = servlet.getRequest();
            body.setInstance(URI.create(http.getRequestURI()));
        }
        return ResponseEntity.status(body.getStatus()).headers(headers).body(body);
    }
}

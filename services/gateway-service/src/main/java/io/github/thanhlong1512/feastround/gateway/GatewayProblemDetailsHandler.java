package io.github.thanhlong1512.feastround.gateway;

import io.github.thanhlong1512.feastround.platform.error.ErrorCode;
import io.github.thanhlong1512.feastround.platform.error.FeastRoundException;
import io.github.thanhlong1512.feastround.platform.error.ProblemDetailsHandler;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpTimeoutException;
import org.apache.hc.client5.http.ConnectTimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.context.request.WebRequest;

/**
 * The platform's problem details, plus the errors only a gateway has: the service behind a route is down, slow or
 * breaks the exchange. The client gets a FeastRound error code; the log keeps the service URL, the client does not.
 */
@RestControllerAdvice
class GatewayProblemDetailsHandler extends ProblemDetailsHandler {

    private static final Logger LOG = LoggerFactory.getLogger(GatewayProblemDetailsHandler.class);

    @ExceptionHandler(ResourceAccessException.class)
    ResponseEntity<Object> handleService(ResourceAccessException ex, WebRequest request) {
        ErrorCode error = classify(ex);
        LOG.warn("{}: {}", error.title(), ex.getMessage());
        String detail = error == GatewayErrors.SERVICE_UNAVAILABLE
                ? "The service behind this path is not available. Try again shortly."
                : error == GatewayErrors.SERVICE_TIMEOUT
                        ? "The service behind this path did not answer in time. Check the result before retrying."
                        : "The service behind this path did not complete the request.";
        return handleFeastRound(new FeastRoundException(error, detail, ex), request);
    }

    static ErrorCode classify(Throwable ex) {
        for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
            // ConnectTimeoutException is Apache HttpClient's; the Http* exceptions are the JDK client's.
            if (cause instanceof ConnectException
                    || cause instanceof ConnectTimeoutException
                    || cause instanceof HttpConnectTimeoutException) {
                return GatewayErrors.SERVICE_UNAVAILABLE;
            }
            if (cause instanceof HttpTimeoutException || cause instanceof SocketTimeoutException) {
                return GatewayErrors.SERVICE_TIMEOUT;
            }
        }
        return GatewayErrors.BAD_GATEWAY;
    }
}

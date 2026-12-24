package io.github.thanhlong1512.feastround.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpTimeoutException;
import org.apache.hc.client5.http.ConnectTimeoutException;
import org.apache.hc.client5.http.HttpHostConnectException;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.ResourceAccessException;

/** The cases the integration tests cannot set up cheaply: each kind of I/O failure gets its own status. */
class GatewayProblemDetailsHandlerTest {

    private static ResourceAccessException failure(IOException cause) {
        return new ResourceAccessException("I/O error on GET request", cause);
    }

    @Test
    void refusedOrUnreachableMeansUnavailable() {
        assertThat(GatewayProblemDetailsHandler.classify(failure(new ConnectException())))
                .isEqualTo(GatewayErrors.SERVICE_UNAVAILABLE);
        assertThat(GatewayProblemDetailsHandler.classify(failure(new HttpConnectTimeoutException("connect"))))
                .isEqualTo(GatewayErrors.SERVICE_UNAVAILABLE);
        assertThat(GatewayProblemDetailsHandler.classify(failure(new HttpHostConnectException("refused"))))
                .isEqualTo(GatewayErrors.SERVICE_UNAVAILABLE);
        assertThat(GatewayProblemDetailsHandler.classify(failure(new ConnectTimeoutException("connect"))))
                .isEqualTo(GatewayErrors.SERVICE_UNAVAILABLE);
    }

    @Test
    void noAnswerInTimeMeansTimeout() {
        assertThat(GatewayProblemDetailsHandler.classify(failure(new HttpTimeoutException("read"))))
                .isEqualTo(GatewayErrors.SERVICE_TIMEOUT);
        assertThat(GatewayProblemDetailsHandler.classify(failure(new SocketTimeoutException())))
                .isEqualTo(GatewayErrors.SERVICE_TIMEOUT);
    }

    @Test
    void anyOtherBreakMeansBadGateway() {
        assertThat(GatewayProblemDetailsHandler.classify(failure(new IOException("Connection reset"))))
                .isEqualTo(GatewayErrors.BAD_GATEWAY);
    }
}

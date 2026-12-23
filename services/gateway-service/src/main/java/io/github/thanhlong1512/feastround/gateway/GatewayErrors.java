package io.github.thanhlong1512.feastround.gateway;

import io.github.thanhlong1512.feastround.platform.error.ErrorCode;
import org.springframework.http.HttpStatus;

/** What a client is told when the gateway cannot get an answer from the service behind it. */
final class GatewayErrors {

    /** The service is not running or cannot be reached. Retrying later may work. */
    static final ErrorCode SERVICE_UNAVAILABLE =
            new ErrorCode("FR-GATEWAY-001", HttpStatus.SERVICE_UNAVAILABLE, "Service unavailable");

    /** The service was reached but did not answer in time. The request may or may not have been carried out. */
    static final ErrorCode SERVICE_TIMEOUT =
            new ErrorCode("FR-GATEWAY-002", HttpStatus.GATEWAY_TIMEOUT, "Service timeout");

    /** The service was reached but the exchange broke, for example the connection was reset. */
    static final ErrorCode BAD_GATEWAY = new ErrorCode("FR-GATEWAY-003", HttpStatus.BAD_GATEWAY, "Bad gateway");

    private GatewayErrors() {}
}

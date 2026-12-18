package io.github.thanhlong1512.feastround.platform.error;

import java.util.Objects;

/**
 * A business error that becomes a problem details response with its {@link ErrorCode}. The detail is sent to the
 * client, so it must not contain personal data or internal details.
 */
public class FeastRoundException extends RuntimeException {

    private final transient ErrorCode errorCode;

    public FeastRoundException(ErrorCode errorCode, String detail) {
        super(detail);
        this.errorCode = Objects.requireNonNull(errorCode, "errorCode");
    }

    public FeastRoundException(ErrorCode errorCode, String detail, Throwable cause) {
        super(detail, cause);
        this.errorCode = Objects.requireNonNull(errorCode, "errorCode");
    }

    public ErrorCode errorCode() {
        return errorCode;
    }
}

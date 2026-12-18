package io.github.thanhlong1512.feastround.platform.error;

import org.springframework.http.HttpStatus;

/** Errors that any service can return. Service-specific codes live in each service. */
public final class CommonErrors {

    public static final ErrorCode VALIDATION_FAILED =
            new ErrorCode("FR-COMMON-001", HttpStatus.BAD_REQUEST, "Validation failed");
    public static final ErrorCode BAD_REQUEST = new ErrorCode("FR-COMMON-002", HttpStatus.BAD_REQUEST, "Bad request");
    public static final ErrorCode NOT_FOUND = new ErrorCode("FR-COMMON-003", HttpStatus.NOT_FOUND, "Not found");
    public static final ErrorCode METHOD_NOT_ALLOWED =
            new ErrorCode("FR-COMMON-004", HttpStatus.METHOD_NOT_ALLOWED, "Method not allowed");
    public static final ErrorCode UNSUPPORTED_MEDIA_TYPE =
            new ErrorCode("FR-COMMON-005", HttpStatus.UNSUPPORTED_MEDIA_TYPE, "Unsupported media type");
    public static final ErrorCode NOT_ACCEPTABLE =
            new ErrorCode("FR-COMMON-006", HttpStatus.NOT_ACCEPTABLE, "Not acceptable");
    public static final ErrorCode REQUEST_FAILED =
            new ErrorCode("FR-COMMON-098", HttpStatus.BAD_REQUEST, "Request could not be processed");
    public static final ErrorCode INTERNAL_ERROR =
            new ErrorCode("FR-COMMON-099", HttpStatus.INTERNAL_SERVER_ERROR, "Internal error");

    private CommonErrors() {}

    /** The common error for a status that Spring MVC reports on its own, such as 404 or 405. */
    static ErrorCode forStatus(int status) {
        return switch (status) {
            case 400 -> BAD_REQUEST;
            case 404 -> NOT_FOUND;
            case 405 -> METHOD_NOT_ALLOWED;
            case 406 -> NOT_ACCEPTABLE;
            case 415 -> UNSUPPORTED_MEDIA_TYPE;
            default -> status >= 500 ? INTERNAL_ERROR : REQUEST_FAILED;
        };
    }
}

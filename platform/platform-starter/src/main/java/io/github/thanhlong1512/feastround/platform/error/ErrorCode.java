package io.github.thanhlong1512.feastround.platform.error;

import java.util.Objects;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;

/**
 * A stable, documented error that clients can act on. The code never changes once released; the title is a short
 * human summary in English.
 *
 * @param code for example {@code FR-BOOKING-001}: FR, the area, a three-digit number
 * @param status the HTTP status that goes with it
 * @param title a short summary that does not depend on the request
 */
public record ErrorCode(String code, HttpStatus status, String title) {

    private static final Pattern FORMAT = Pattern.compile("FR-[A-Z]+-\\d{3}");

    public ErrorCode {
        Objects.requireNonNull(code, "code");
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(title, "title");
        if (!FORMAT.matcher(code).matches()) {
            throw new IllegalArgumentException("Error code must look like FR-AREA-123: " + code);
        }
    }
}

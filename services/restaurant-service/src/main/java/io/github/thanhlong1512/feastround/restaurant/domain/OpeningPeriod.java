package io.github.thanhlong1512.feastround.restaurant.domain;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.Objects;

/**
 * One opening period in the restaurant's local time. A period that closes earlier than it opens ends after midnight,
 * on the next day: drinking places often close at 2 in the morning.
 */
public record OpeningPeriod(DayOfWeek day, LocalTime opens, LocalTime closes) {

    public OpeningPeriod {
        Objects.requireNonNull(day, "day");
        Objects.requireNonNull(opens, "opens");
        Objects.requireNonNull(closes, "closes");
        if (opens.equals(closes)) {
            throw new IllegalArgumentException("An opening period cannot open and close at " + opens);
        }
    }

    /** Whether the period ends on the next day. */
    public boolean endsAfterMidnight() {
        return closes.isBefore(opens);
    }
}

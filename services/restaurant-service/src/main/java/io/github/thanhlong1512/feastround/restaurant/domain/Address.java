package io.github.thanhlong1512.feastround.restaurant.domain;

import java.util.Objects;

/**
 * A Vietnamese address after the 2025 reform, which removed districts.
 *
 * @param line house number and street
 * @param ward ward or commune
 * @param province province or centrally run city
 */
public record Address(String line, String ward, String province) {

    public Address {
        Objects.requireNonNull(line, "line");
        Objects.requireNonNull(ward, "ward");
        Objects.requireNonNull(province, "province");
    }
}

package io.github.thanhlong1512.feastround.restaurant.domain;

/**
 * What one person usually spends, in whole đồng: VND has no minor unit, so 150000 is 150,000 đ.
 *
 * @param minPerPerson the low end
 * @param maxPerPerson the high end, never below the low end
 */
public record PriceRange(long minPerPerson, long maxPerPerson) {

    public PriceRange {
        if (minPerPerson < 0 || maxPerPerson < minPerPerson) {
            throw new IllegalArgumentException(
                    "Invalid price range: " + minPerPerson + " to " + maxPerPerson + " per person");
        }
    }
}

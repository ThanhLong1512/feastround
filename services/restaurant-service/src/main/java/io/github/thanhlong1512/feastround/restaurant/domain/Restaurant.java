package io.github.thanhlong1512.feastround.restaurant.domain;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * A restaurant as diners see it before they book: where it is, when it is open, what it serves and costs, where a
 * party can sit and what it offers. One restaurant is one branch; the tenant is its owner or chain.
 *
 * @param description free text written by the restaurant, if any
 * @param phone in international format, if the restaurant gives one
 * @param priceRange what one person usually spends, if the restaurant says
 */
public record Restaurant(
        UUID id,
        UUID tenantId,
        String slug,
        String name,
        Optional<String> description,
        Optional<String> phone,
        Address address,
        Set<Cuisine> cuisines,
        Optional<PriceRange> priceRange,
        List<OpeningPeriod> openingHours,
        List<Area> areas,
        Set<Amenity> amenities) {

    public Restaurant {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(tenantId, "tenantId");
        Objects.requireNonNull(slug, "slug");
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(description, "description");
        Objects.requireNonNull(phone, "phone");
        Objects.requireNonNull(address, "address");
        Objects.requireNonNull(priceRange, "priceRange");
        cuisines = Set.copyOf(cuisines);
        openingHours = List.copyOf(openingHours);
        areas = List.copyOf(areas);
        amenities = Set.copyOf(amenities);
        if (name.isBlank()) {
            throw new IllegalArgumentException("A restaurant needs a name");
        }
    }
}

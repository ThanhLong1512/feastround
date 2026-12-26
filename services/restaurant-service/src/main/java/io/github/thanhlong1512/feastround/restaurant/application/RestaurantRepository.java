package io.github.thanhlong1512.feastround.restaurant.application;

import io.github.thanhlong1512.feastround.restaurant.domain.Restaurant;
import java.util.Optional;
import java.util.UUID;

/** Outbound port: where restaurants are stored. */
public interface RestaurantRepository {

    /** The restaurant with this id, only if it is published; a draft is as good as absent. */
    Optional<Restaurant> findPublished(UUID id);
}

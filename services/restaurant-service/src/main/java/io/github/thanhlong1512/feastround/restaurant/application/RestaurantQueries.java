package io.github.thanhlong1512.feastround.restaurant.application;

import io.github.thanhlong1512.feastround.restaurant.domain.Restaurant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Reading restaurants for diners. Needs no tenant: only published restaurants are visible. */
@Service
public class RestaurantQueries {

    private final RestaurantRepository restaurants;

    public RestaurantQueries(RestaurantRepository restaurants) {
        this.restaurants = restaurants;
    }

    /** One transaction, so the restaurant, its hours and its areas are read from the same snapshot. */
    @Transactional(readOnly = true)
    public Optional<Restaurant> publishedRestaurant(UUID id) {
        return restaurants.findPublished(id);
    }
}

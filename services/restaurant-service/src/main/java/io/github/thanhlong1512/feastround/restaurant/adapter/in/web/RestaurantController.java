package io.github.thanhlong1512.feastround.restaurant.adapter.in.web;

import io.github.thanhlong1512.feastround.platform.error.CommonErrors;
import io.github.thanhlong1512.feastround.platform.error.FeastRoundException;
import io.github.thanhlong1512.feastround.restaurant.adapter.in.web.api.RestaurantsApi;
import io.github.thanhlong1512.feastround.restaurant.adapter.in.web.api.model.Address;
import io.github.thanhlong1512.feastround.restaurant.adapter.in.web.api.model.Amenity;
import io.github.thanhlong1512.feastround.restaurant.adapter.in.web.api.model.Area;
import io.github.thanhlong1512.feastround.restaurant.adapter.in.web.api.model.AreaType;
import io.github.thanhlong1512.feastround.restaurant.adapter.in.web.api.model.Cuisine;
import io.github.thanhlong1512.feastround.restaurant.adapter.in.web.api.model.DayOfWeek;
import io.github.thanhlong1512.feastround.restaurant.adapter.in.web.api.model.Money;
import io.github.thanhlong1512.feastround.restaurant.adapter.in.web.api.model.OpeningPeriod;
import io.github.thanhlong1512.feastround.restaurant.adapter.in.web.api.model.PriceRange;
import io.github.thanhlong1512.feastround.restaurant.adapter.in.web.api.model.Restaurant;
import io.github.thanhlong1512.feastround.restaurant.application.RestaurantQueries;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

/**
 * Implements the generated {@link RestaurantsApi}, so the paths, parameters and response types come from
 * api/openapi/restaurant.yaml: a spec change this class does not follow fails to compile.
 */
@RestController
class RestaurantController implements RestaurantsApi {

    private static final DateTimeFormatter HOURS_AND_MINUTES = DateTimeFormatter.ofPattern("HH:mm");
    private static final String VND = "VND";

    private final RestaurantQueries queries;

    RestaurantController(RestaurantQueries queries) {
        this.queries = queries;
    }

    @Override
    public ResponseEntity<Restaurant> getRestaurant(UUID restaurantId) {
        return queries.publishedRestaurant(restaurantId)
                .map(RestaurantController::toApi)
                .map(ResponseEntity::ok)
                .orElseThrow(() -> new FeastRoundException(CommonErrors.NOT_FOUND, "No restaurant with this id."));
    }

    /** Named setters, never positional constructors: a renamed property must break the build, not shift values. */
    private static Restaurant toApi(io.github.thanhlong1512.feastround.restaurant.domain.Restaurant restaurant) {
        var address = restaurant.address();
        return new Restaurant()
                .id(restaurant.id())
                .slug(restaurant.slug())
                .name(restaurant.name())
                .description(restaurant.description().orElse(null))
                .phone(restaurant.phone().orElse(null))
                .address(new Address().line(address.line()).ward(address.ward()).province(address.province()))
                .cuisines(sorted(restaurant.cuisines(), cuisine -> Cuisine.valueOf(cuisine.name())))
                .priceRange(restaurant
                        .priceRange()
                        .map(range -> new PriceRange()
                                .min(money(range.minPerPerson()))
                                .max(money(range.maxPerPerson())))
                        .orElse(null))
                .openingHours(restaurant.openingHours().stream()
                        .map(period -> new OpeningPeriod()
                                .dayOfWeek(DayOfWeek.valueOf(period.day().name()))
                                .opens(time(period.opens()))
                                .closes(time(period.closes())))
                        .toList())
                .areas(restaurant.areas().stream()
                        .map(area -> new Area()
                                .id(area.id())
                                .type(AreaType.valueOf(area.type().name()))
                                .name(area.name()))
                        .toList())
                .amenities(sorted(restaurant.amenities(), amenity -> Amenity.valueOf(amenity.name())));
    }

    private static Money money(long dong) {
        return new Money().amount(dong).currency(VND);
    }

    /** Sets come out in the order of their enum, so the same restaurant always gives the same JSON. */
    private static <D extends Enum<D>, A> List<A> sorted(Collection<D> values, Function<D, A> toApi) {
        return values.stream().sorted().map(toApi).toList();
    }

    private static String time(LocalTime time) {
        return time.format(HOURS_AND_MINUTES);
    }
}

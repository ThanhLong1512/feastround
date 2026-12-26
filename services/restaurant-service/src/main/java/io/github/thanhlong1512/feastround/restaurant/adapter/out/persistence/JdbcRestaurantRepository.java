package io.github.thanhlong1512.feastround.restaurant.adapter.out.persistence;

import io.github.thanhlong1512.feastround.restaurant.application.RestaurantRepository;
import io.github.thanhlong1512.feastround.restaurant.domain.Address;
import io.github.thanhlong1512.feastround.restaurant.domain.Amenity;
import io.github.thanhlong1512.feastround.restaurant.domain.Area;
import io.github.thanhlong1512.feastround.restaurant.domain.AreaType;
import io.github.thanhlong1512.feastround.restaurant.domain.Cuisine;
import io.github.thanhlong1512.feastround.restaurant.domain.OpeningPeriod;
import io.github.thanhlong1512.feastround.restaurant.domain.PriceRange;
import io.github.thanhlong1512.feastround.restaurant.domain.Restaurant;
import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.DayOfWeek;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Restaurants in PostgreSQL. Row-level security decides what is visible: without a tenant, only published
 * restaurants and their hours and areas (ADR-0004). The {@code published} condition is repeated here so the query says
 * what it means even if a tenant is set.
 */
@Repository
class JdbcRestaurantRepository implements RestaurantRepository {

    private final JdbcClient jdbc;

    JdbcRestaurantRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<Restaurant> findPublished(UUID id) {
        return jdbc.sql("""
                        select id, tenant_id, slug, name, description, phone, address_line, ward, province,
                               cuisines, amenities, price_min, price_max
                        from restaurant
                        where id = :id and published
                        """)
                .param("id", id)
                .query((rs, row) -> new Row(rs))
                .optional()
                .map(row -> row.toRestaurant(openingHours(id), areas(id)));
    }

    private List<OpeningPeriod> openingHours(UUID restaurantId) {
        return jdbc.sql("""
                        select day_of_week, opens, closes
                        from opening_period
                        where restaurant_id = :id
                        order by day_of_week, opens
                        """)
                .param("id", restaurantId)
                .query((rs, row) -> new OpeningPeriod(
                        DayOfWeek.of(rs.getInt("day_of_week")),
                        rs.getTime("opens").toLocalTime(),
                        rs.getTime("closes").toLocalTime()))
                .list();
    }

    private List<Area> areas(UUID restaurantId) {
        return jdbc.sql("""
                        select id, type, name
                        from area
                        where restaurant_id = :id
                        order by position, name
                        """)
                .param("id", restaurantId)
                .query((rs, row) -> new Area(
                        rs.getObject("id", UUID.class), AreaType.valueOf(rs.getString("type")), rs.getString("name")))
                .list();
    }

    /** The restaurant row, read while the result set is open. */
    private static final class Row {
        private final UUID id;
        private final UUID tenantId;
        private final String slug;
        private final String name;
        private final String description;
        private final String phone;
        private final Address address;
        private final Set<Cuisine> cuisines;
        private final Set<Amenity> amenities;
        private final Optional<PriceRange> priceRange;

        Row(ResultSet rs) throws SQLException {
            id = rs.getObject("id", UUID.class);
            tenantId = rs.getObject("tenant_id", UUID.class);
            slug = rs.getString("slug");
            name = rs.getString("name");
            description = rs.getString("description");
            phone = rs.getString("phone");
            address = new Address(rs.getString("address_line"), rs.getString("ward"), rs.getString("province"));
            cuisines = enums(rs.getArray("cuisines"), Cuisine::valueOf);
            amenities = enums(rs.getArray("amenities"), Amenity::valueOf);
            long min = rs.getLong("price_min");
            priceRange = rs.wasNull() ? Optional.empty() : Optional.of(new PriceRange(min, rs.getLong("price_max")));
        }

        Restaurant toRestaurant(List<OpeningPeriod> openingHours, List<Area> areas) {
            return new Restaurant(
                    id,
                    tenantId,
                    slug,
                    name,
                    Optional.ofNullable(description),
                    Optional.ofNullable(phone),
                    address,
                    cuisines,
                    priceRange,
                    openingHours,
                    areas,
                    amenities);
        }

        private static <E extends Enum<E>> Set<E> enums(Array array, Function<String, E> parse) throws SQLException {
            return Arrays.stream((String[]) array.getArray()).map(parse).collect(Collectors.toUnmodifiableSet());
        }
    }
}

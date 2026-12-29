package io.github.thanhlong1512.feastround.restaurant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.thanhlong1512.feastround.platform.tenant.Tenancy;
import io.github.thanhlong1512.feastround.platform.tenant.TenantContext;
import io.github.thanhlong1512.feastround.platform.test.ApiContract;
import io.github.thanhlong1512.feastround.platform.test.ServicePostgres;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * GET /api/v1/restaurants/{restaurantId} against PostgreSQL set up like local development. Every response is checked
 * against api/openapi/restaurant.yaml, and the row-level security of the restaurant tables is checked as the
 * service's own database role.
 */
@SpringBootTest
@AutoConfigureMockMvc
class RestaurantApiTest {

    private static final ApiContract CONTRACT = ApiContract.of("restaurant");

    private static final UUID TENANT_A = UUID.fromString("aaaaaaaa-0000-7000-8000-000000000001");
    private static final UUID TENANT_B = UUID.fromString("bbbbbbbb-0000-7000-8000-000000000002");

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        ServicePostgres.forService("restaurant").register(registry);
    }

    @Autowired
    MockMvcTester mvc;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    TransactionTemplate transactions;

    private UUID published;
    private UUID draft;
    private UUID otherTenantsDraft;

    @BeforeEach
    void restaurants() {
        published = UUID.randomUUID();
        draft = UUID.randomUUID();
        otherTenantsDraft = UUID.randomUUID();
        asTenant(TENANT_A, () -> {
            insertRestaurant(published, TENANT_A, true);
            insertRestaurant(draft, TENANT_A, false);
            jdbc.sql("""
                            insert into opening_period (restaurant_id, tenant_id, day_of_week, opens, closes) values
                              (:id, :tenant, 6, '16:00', '02:00'),
                              (:id, :tenant, 1, '16:00', '23:30')
                            """).param("id", published).param("tenant", TENANT_A).update();
            jdbc.sql("""
                            insert into area (id, restaurant_id, tenant_id, type, name, position) values
                              (:upstairs, :id, :tenant, 'AIR_CONDITIONED', 'Lầu 1 máy lạnh', 2),
                              (:ground, :id, :tenant, 'INDOOR', 'Tầng trệt', 1)
                            """)
                    .param("upstairs", UUID.randomUUID())
                    .param("ground", UUID.randomUUID())
                    .param("id", published)
                    .param("tenant", TENANT_A)
                    .update();
            return null;
        });
        asTenant(TENANT_B, () -> insertRestaurant(otherTenantsDraft, TENANT_B, false));
    }

    @Test
    void aPublishedRestaurantIsPublicAndFollowsTheContract() {
        MvcTestResult result =
                mvc.get().uri("/api/v1/restaurants/{id}", published).exchange();

        var json = assertThat(result).hasStatusOk().bodyJson();
        json.extractingPath("$.id").isEqualTo(published.toString());
        json.extractingPath("$.slug")
                .isEqualTo("oc-gio-chieu-" + published.toString().substring(0, 8));
        json.extractingPath("$.address.province").isEqualTo("Thành phố Hồ Chí Minh");
        json.extractingPath("$.cuisines").isEqualTo(List.of("SEAFOOD", "SNAILS"));
        json.extractingPath("$.priceRange.min").isEqualTo(java.util.Map.of("amount", 150000, "currency", "VND"));
        json.extractingPath("$.openingHours[0]")
                .isEqualTo(java.util.Map.of("dayOfWeek", "MONDAY", "opens", "16:00", "closes", "23:30"));
        json.extractingPath("$.openingHours[1].closes").isEqualTo("02:00");
        json.extractingPath("$.areas[*].type").isEqualTo(List.of("INDOOR", "AIR_CONDITIONED"));
        json.extractingPath("$.amenities").isEqualTo(List.of("MOTORBIKE_PARKING", "SPORTS_SCREEN"));
        CONTRACT.assertFollowed(result);
    }

    @Test
    void aDraftIsNotFound() {
        MvcTestResult result = mvc.get().uri("/api/v1/restaurants/{id}", draft).exchange();

        assertThat(result).hasStatus(404).bodyJson().extractingPath("$.code").isEqualTo("FR-COMMON-003");
        CONTRACT.assertFollowed(result);
    }

    @Test
    void anUnknownRestaurantIsNotFound() {
        MvcTestResult result =
                mvc.get().uri("/api/v1/restaurants/{id}", UUID.randomUUID()).exchange();

        assertThat(result).hasStatus(404);
        CONTRACT.assertFollowed(result);
    }

    @Test
    void anIdThatIsNotAUuidIsABadRequest() {
        MvcTestResult result = mvc.get().uri("/api/v1/restaurants/not-a-uuid").exchange();

        assertThat(result)
                .hasStatus(400)
                .bodyJson()
                .extractingPath("$.code")
                .asString()
                .startsWith("FR-COMMON-");
    }

    @Test
    void onlyReadingIsPublic() {
        assertThat(mvc.delete().uri("/api/v1/restaurants/{id}", published)).hasStatus(401);
    }

    @Test
    void withoutATenantOnlyPublishedRestaurantsAreVisible() {
        List<UUID> visible = jdbc.sql("select id from restaurant where id in (:ids)")
                .param("ids", List.of(published, draft, otherTenantsDraft))
                .query(UUID.class)
                .list();

        assertThat(visible).containsExactly(published);
    }

    @Test
    void aTenantSeesItsOwnDraftsButNeverAnotherTenants() {
        List<UUID> visible = asTenant(
                TENANT_A,
                () -> jdbc.sql("select id from restaurant where id in (:ids)")
                        .param("ids", List.of(published, draft, otherTenantsDraft))
                        .query(UUID.class)
                        .list());

        assertThat(visible).containsExactlyInAnyOrder(published, draft);
    }

    @Test
    void aTenantCannotChangeAnotherTenantsRestaurant() {
        int changed = asTenant(
                TENANT_A,
                () -> jdbc.sql("update restaurant set name = 'taken' where id = :id")
                        .param("id", otherTenantsDraft)
                        .update());

        assertThat(changed).isZero();
    }

    @Test
    void aTenantCannotWriteARestaurantForAnotherTenant() {
        assertThatThrownBy(() -> asTenant(TENANT_A, () -> insertRestaurant(UUID.randomUUID(), TENANT_B, true)))
                .isInstanceOf(DataAccessException.class)
                .rootCause()
                .hasMessageContaining("row-level security");
    }

    @Test
    void nobodyCanWriteWithoutATenant() {
        assertThatThrownBy(() -> transactions.execute(status -> insertRestaurant(UUID.randomUUID(), TENANT_A, true)))
                .isInstanceOf(DataAccessException.class)
                .rootCause()
                .hasMessageContaining("row-level security");
    }

    /**
     * Runs as the staff of a tenant would: the tenant comes from {@link TenantContext}, and the platform's transaction
     * manager sets it for this one transaction (ADR-0004). Nothing here sets {@code app.tenant_id} by hand.
     */
    private <T> T asTenant(UUID tenant, Supplier<T> work) {
        return TenantContext.callAs(new Tenancy(tenant, null), () -> transactions.execute(status -> work.get()));
    }

    private int insertRestaurant(UUID id, UUID tenant, boolean published) {
        return jdbc.sql("""
                        insert into restaurant (id, tenant_id, slug, name, description, phone, address_line, ward,
                                                province, cuisines, amenities, price_min, price_max, published)
                        values (:id, :tenant, :slug, 'Ốc Gió Chiều', 'Ốc và hải sản tươi, mở tới khuya.',
                                '+842838123456', '88 Đường Số 7', 'Phường Bình Trưng', 'Thành phố Hồ Chí Minh',
                                '{SNAILS,SEAFOOD}', '{SPORTS_SCREEN,MOTORBIKE_PARKING}', 150000, 300000, :published)
                        """)
                .param("id", id)
                .param("tenant", tenant)
                .param("slug", "oc-gio-chieu-" + id.toString().substring(0, 8))
                .param("published", published)
                .update();
    }
}

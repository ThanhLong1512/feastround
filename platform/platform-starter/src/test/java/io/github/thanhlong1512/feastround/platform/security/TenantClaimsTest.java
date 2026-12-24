package io.github.thanhlong1512.feastround.platform.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.thanhlong1512.feastround.platform.tenant.Tenancy;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

class TenantClaimsTest {

    private static final String TENANT = "01940000-0000-7000-8000-000000000001";
    private static final String RESTAURANT = "01940000-0000-7000-8000-000000000101";

    @Test
    void aDinerBelongsToNoTenant() {
        assertThat(TenantClaims.from(Map.of("sub", "someone"))).isEqualTo(Tenancy.NONE);
    }

    @Test
    void aManagerBelongsToATenant() {
        assertThat(TenantClaims.from(Map.of("tenant_id", TENANT)))
                .isEqualTo(new Tenancy(UUID.fromString(TENANT), null));
    }

    @Test
    void aHostAlsoBelongsToARestaurant() {
        assertThat(TenantClaims.from(Map.of("tenant_id", TENANT, "restaurant_id", RESTAURANT)))
                .isEqualTo(new Tenancy(UUID.fromString(TENANT), UUID.fromString(RESTAURANT)));
    }

    @Test
    void aRestaurantWithoutATenantIsRefused() {
        assertThatThrownBy(() -> TenantClaims.from(Map.of("restaurant_id", RESTAURANT)))
                .isInstanceOf(TenantClaims.InvalidTenantClaimsException.class);
    }

    static List<Object> malformed() {
        return List.of(
                "0194ABCD-0000-7000-8000-00000000000F",
                TENANT.replace("-", ""),
                " " + TENANT,
                TENANT + "\n",
                "",
                "tenant-1",
                42,
                true,
                List.of(TENANT),
                Map.of("id", TENANT));
    }

    @ParameterizedTest
    @MethodSource("malformed")
    void aClaimThatIsNotALowerCaseUuidIsRefused(Object value) {
        for (String claim : List.of("tenant_id", "restaurant_id")) {
            Map<String, Object> claims = new HashMap<>(Map.of("tenant_id", TENANT));
            claims.put(claim, value);

            assertThatThrownBy(() -> TenantClaims.from(claims))
                    .isInstanceOf(TenantClaims.InvalidTenantClaimsException.class);
        }
    }
}

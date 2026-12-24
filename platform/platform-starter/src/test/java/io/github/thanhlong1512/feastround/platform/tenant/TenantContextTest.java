package io.github.thanhlong1512.feastround.platform.tenant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.thanhlong1512.feastround.platform.error.AuthErrors;
import io.github.thanhlong1512.feastround.platform.error.FeastRoundException;
import java.util.UUID;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;

class TenantContextTest {

    private static final UUID TENANT = UUID.fromString("01940000-0000-7000-8000-000000000001");
    private static final UUID RESTAURANT = UUID.fromString("01940000-0000-7000-8000-000000000101");

    @Test
    void outsideARequestThereIsNoTenant() {
        assertThat(TenantContext.current()).isEqualTo(Tenancy.NONE);
        assertThat(TenantContext.tenantId()).isEmpty();
    }

    @Test
    void theTenancyHoldsOnlyWhileTheOperationRuns() {
        UUID seen = TenantContext.callAs(new Tenancy(TENANT, RESTAURANT), TenantContext::requireRestaurant);

        assertThat(seen).isEqualTo(RESTAURANT);
        assertThat(TenantContext.current()).isEqualTo(Tenancy.NONE);
    }

    @Test
    void anotherThreadDoesNotInheritTheTenancy() throws Exception {
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            Tenancy elsewhere = TenantContext.callAs(
                    new Tenancy(TENANT, null),
                    () -> executor.submit(TenantContext::current).get());

            assertThat(elsewhere).isEqualTo(Tenancy.NONE);
        }
    }

    @Test
    void requiringWhatTheCallerDoesNotHaveIsForbidden() {
        assertThatThrownBy(TenantContext::requireTenant)
                .isInstanceOfSatisfying(
                        FeastRoundException.class,
                        ex -> assertThat(ex.errorCode()).isEqualTo(AuthErrors.AUTH_FORBIDDEN));

        assertThatThrownBy(() -> TenantContext.callAs(new Tenancy(TENANT, null), TenantContext::requireRestaurant))
                .isInstanceOfSatisfying(
                        FeastRoundException.class,
                        ex -> assertThat(ex.errorCode()).isEqualTo(AuthErrors.AUTH_FORBIDDEN));
    }

    @Test
    void aRestaurantNeverComesWithoutATenant() {
        assertThatIllegalArgumentException().isThrownBy(() -> new Tenancy(null, RESTAURANT));
    }
}

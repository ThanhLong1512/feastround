package io.github.thanhlong1512.feastround.floor;

import io.github.thanhlong1512.feastround.platform.test.ServiceBaselineTests;
import io.github.thanhlong1512.feastround.platform.test.ServicePostgres;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** The whole service against PostgreSQL set up exactly like local development; the checks are shared. */
class FloorServiceIntegrationTest extends ServiceBaselineTests {

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        ServicePostgres.forService("floor").register(registry);
    }

    FloorServiceIntegrationTest() {
        super("floor");
    }
}

package io.github.thanhlong1512.feastround.payment;

import io.github.thanhlong1512.feastround.platform.test.ServiceBaselineTests;
import io.github.thanhlong1512.feastround.platform.test.ServicePostgres;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** The whole service against PostgreSQL set up exactly like local development; the checks are shared. */
class PaymentServiceIntegrationTest extends ServiceBaselineTests {

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        ServicePostgres.forService("payment").register(registry);
    }

    PaymentServiceIntegrationTest() {
        super("payment");
    }
}

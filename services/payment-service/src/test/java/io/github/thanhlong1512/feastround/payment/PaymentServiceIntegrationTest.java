package io.github.thanhlong1512.feastround.payment;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.thanhlong1512.feastround.platform.test.ServiceBaselineTests;
import io.github.thanhlong1512.feastround.platform.test.ServicePostgres;
import org.junit.jupiter.api.Test;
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

    @Test
    void vnpayNotificationsNeedNoToken() {
        // No handler yet (epic #11), so 404; the point is that it is not 401.
        assertThat(mvc.get().uri("/api/v1/payments/vnpay/ipn?vnp_TxnRef=1")).hasStatus(404);
    }
}

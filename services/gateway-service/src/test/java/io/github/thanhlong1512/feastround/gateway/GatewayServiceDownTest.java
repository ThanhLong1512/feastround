package io.github.thanhlong1512.feastround.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.thanhlong1512.feastround.platform.test.TestRealm;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

/** A service that is not running gives the client a clear 503, not a 500 or a hanging request. */
@SpringBootTest
@AutoConfigureMockMvc
class GatewayServiceDownTest {

    @DynamicPropertySource
    static void bookingIsDown(DynamicPropertyRegistry registry) {
        TestRealm.shared().register(registry);
        registry.add("BOOKING_URL", FakeService::nobodyListening);
    }

    @Autowired
    MockMvcTester mvc;

    @Test
    void aServiceThatIsDownGives503() {
        var problem = assertThat(mvc.get()
                        .uri("/api/v1/bookings")
                        .header(
                                HttpHeaders.AUTHORIZATION,
                                "Bearer " + TestRealm.shared().sign(TestRealm.diner())))
                .hasStatus(503)
                .bodyJson();

        problem.extractingPath("$.code").isEqualTo("FR-GATEWAY-001");
        problem.extractingPath("$.title").isEqualTo("Service unavailable");
        problem.extractingPath("$.instance").isEqualTo("/api/v1/bookings");
    }
}

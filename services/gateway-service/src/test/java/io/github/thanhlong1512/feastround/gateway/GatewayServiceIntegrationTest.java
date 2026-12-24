package io.github.thanhlong1512.feastround.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.thanhlong1512.feastround.platform.test.OperationsBaselineTests;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** The gateway in front of four fake services: where each path goes, what reaches the service, and the errors. */
class GatewayServiceIntegrationTest extends OperationsBaselineTests {

    private static final Map<String, FakeService> SERVICES = Map.of(
            "booking", FakeService.start("booking"),
            "restaurant", FakeService.start("restaurant"),
            "payment", FakeService.start("payment"),
            "floor", FakeService.start("floor"));

    @DynamicPropertySource
    static void services(DynamicPropertyRegistry registry) {
        SERVICES.forEach((name, service) -> registry.add(name.toUpperCase() + "_URL", service::url));
        // Shorter than FakeService.SLOW, so the slow path times out quickly.
        registry.add("spring.http.clients.read-timeout", () -> "1s");
    }

    GatewayServiceIntegrationTest() {
        super("gateway");
    }

    @BeforeEach
    void forgetEarlierRequests() {
        SERVICES.values().forEach(FakeService::forget);
    }

    @AfterAll
    static void stopServices() {
        SERVICES.values().forEach(FakeService::close);
    }

    @ParameterizedTest(name = "{0} goes to {1}")
    @CsvSource({
        "/api/v1/bookings, booking",
        "/api/v1/bookings/0194/cancel, booking",
        "/api/v1/restaurants/0194, restaurant",
        "/api/v1/branches/0194/tables, restaurant",
        "/api/v1/menus/0194, restaurant",
        "/api/v1/deposits/0194, payment",
        "/api/v1/payments/vnpay/ipn, payment",
        "/api/v1/floor/0194/tables, floor"
    })
    void eachResourceGoesToTheServiceThatOwnsIt(String path, String owner) {
        assertThat(mvc.get().uri(path)).hasStatusOk().bodyText().isEqualTo(owner);

        assertThat(SERVICES.get(owner).lastRequest().pathAndQuery()).isEqualTo(path);
        SERVICES.forEach((name, service) -> {
            if (!name.equals(owner)) {
                assertThat(service.lastRequest()).as(name + " got nothing").isNull();
            }
        });
    }

    @Test
    void methodQueryAndBodyArePassedOnUnchanged() {
        assertThat(mvc.post()
                        .uri("/api/v1/bookings?source=web&party=4")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"partySize\":4}"))
                .hasStatusOk();

        FakeService.Received received = SERVICES.get("booking").lastRequest();
        assertThat(received.method()).isEqualTo("POST");
        assertThat(received.pathAndQuery()).isEqualTo("/api/v1/bookings?source=web&party=4");
        assertThat(received.body()).isEqualTo("{\"partySize\":4}");
    }

    @Test
    void tenantAndUserHeadersFromTheClientNeverReachAService() {
        assertThat(mvc.get()
                        .uri("/api/v1/bookings")
                        .header("X-Tenant-Id", "01940000-0000-7000-8000-000000000001")
                        .header("x-tenant-role", "manager")
                        .header("X-USER-ID", "someone-else")
                        .header("Authorization", "Bearer token")
                        .header("X-Request-Id", "abc"))
                .hasStatusOk();

        var headers = SERVICES.get("booking").lastRequest().headers();
        assertThat(headers.keySet())
                .noneMatch(name -> name.toLowerCase().startsWith("x-tenant-")
                        || name.toLowerCase().startsWith("x-user-"));
        assertThat(headers.getFirst("Authorization")).isEqualTo("Bearer token");
        assertThat(headers.getFirst("X-Request-Id")).isEqualTo("abc");
    }

    @Test
    void manyRequestsToOneServiceAreInFlightAtTheSameTime() throws Exception {
        // Each request is answered only once all of them have reached the service, so a connection pool smaller
        // than this would hold some back until they time out with 504.
        int concurrent = 20;
        SERVICES.get("floor").expectTogether(concurrent);

        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<Integer>> statuses = IntStream.range(0, concurrent)
                    .mapToObj(i -> executor.submit(() -> mvc.get()
                            .uri("/api/v1/floor/together")
                            .exchange()
                            .getResponse()
                            .getStatus()))
                    .toList();
            for (Future<Integer> status : statuses) {
                assertThat(status.get()).isEqualTo(200);
            }
        }
    }

    @Test
    void aServiceThatDoesNotAnswerInTimeGives504() {
        assertThat(mvc.get().uri("/api/v1/floor/slow"))
                .hasStatus(504)
                .bodyJson()
                .extractingPath("$.code")
                .isEqualTo("FR-GATEWAY-002");
    }

    @Test
    void aPathWithoutARouteGives404() {
        assertThat(mvc.get().uri("/api/v1/kitchens"))
                .hasStatus(404)
                .bodyJson()
                .extractingPath("$.code")
                .isEqualTo("FR-COMMON-003");
        assertThat(SERVICES.values()).allMatch(service -> service.lastRequest() == null);
    }
}

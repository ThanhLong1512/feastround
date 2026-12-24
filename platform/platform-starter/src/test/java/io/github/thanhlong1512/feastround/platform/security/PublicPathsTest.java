package io.github.thanhlong1512.feastround.platform.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.web.util.matcher.RequestMatcher;

class PublicPathsTest {

    @Test
    void aPathAloneIsPublicForEveryMethod() {
        RequestMatcher ipn = PublicPaths.matcher("/api/v1/payments/vnpay/ipn");

        assertThat(ipn.matches(request("GET", "/api/v1/payments/vnpay/ipn"))).isTrue();
        assertThat(ipn.matches(request("POST", "/api/v1/payments/vnpay/ipn"))).isTrue();
        assertThat(ipn.matches(request("GET", "/api/v1/payments/vnpay/ipn/other")))
                .isFalse();
    }

    @Test
    void aMethodLimitsThePathToThatMethod() {
        RequestMatcher restaurants = PublicPaths.matcher("  GET   /api/v1/restaurants/** ");

        assertThat(restaurants.matches(request("GET", "/api/v1/restaurants/42/menus")))
                .isTrue();
        assertThat(restaurants.matches(request("DELETE", "/api/v1/restaurants/42")))
                .isFalse();
    }

    @Test
    void operationalEndpointsAreReadOnly() {
        RequestMatcher operations = PublicPaths.operations();

        assertThat(operations.matches(request("GET", "/actuator/health/readiness")))
                .isTrue();
        assertThat(operations.matches(request("GET", "/actuator/prometheus"))).isTrue();
        assertThat(operations.matches(request("POST", "/actuator/health"))).isFalse();
        assertThat(operations.matches(request("GET", "/actuator/env"))).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "api/v1/menus", "get /menus", "FETCH /menus", "GET", "GET /menus extra"})
    void anEntryItCannotReadStopsTheStartUp(String entry) {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> PublicPaths.matcher(entry))
                .withMessageContaining("feastround.security.public-paths");
    }

    private static MockHttpServletRequest request(String method, String path) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, path);
        request.setServletPath(path);
        return request;
    }
}

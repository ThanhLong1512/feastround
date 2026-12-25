package io.github.thanhlong1512.feastround.platform.security;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.thanhlong1512.feastround.platform.test.TestRealm;
import io.github.thanhlong1512.feastround.platform.testapp.TestApplication;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

@SpringBootTest(
        classes = TestApplication.class,
        properties = "feastround.security.cors.allowed-origins=http://localhost:3000")
@AutoConfigureMockMvc
class CorsTest {

    private static final String WEB = "http://localhost:3000";

    @DynamicPropertySource
    static void realm(DynamicPropertyRegistry registry) {
        TestRealm.shared().register(registry);
    }

    @Autowired
    MockMvcTester mvc;

    @Test
    void theWebOriginMayAskBeforeCallingWithAToken() {
        MvcTestResult preflight = preflight(WEB, "POST");

        assertThat(preflight).hasStatusOk();
        assertThat(preflight).hasHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, WEB);
        assertThat(preflight.getResponse().getHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_HEADERS))
                .containsIgnoringCase("authorization");
        assertThat(preflight).doesNotContainHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS);
    }

    @Test
    void theWebOriginGetsTheCorsHeadersOnTheActualCall() {
        MvcTestResult call = mvc.get()
                .uri("/me")
                .header(HttpHeaders.ORIGIN, WEB)
                .header(
                        HttpHeaders.AUTHORIZATION,
                        "Bearer " + TestRealm.shared().sign(TestRealm.diner()))
                .exchange();

        assertThat(call).hasStatusOk().hasHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, WEB);
    }

    @Test
    void anyOtherOriginIsRefused() {
        assertThat(preflight("https://evil.example", "GET")).hasStatus(403);
        assertThat(preflight("http://localhost:3001", "GET")).hasStatus(403);
    }

    @Test
    void methodsOutsideTheListAreRefused() {
        assertThat(preflight(WEB, "TRACE")).hasStatus(403);
    }

    private MvcTestResult preflight(String origin, String method) {
        return mvc.options()
                .uri("/me")
                .header(HttpHeaders.ORIGIN, origin)
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, method)
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "authorization,content-type")
                .exchange();
    }
}

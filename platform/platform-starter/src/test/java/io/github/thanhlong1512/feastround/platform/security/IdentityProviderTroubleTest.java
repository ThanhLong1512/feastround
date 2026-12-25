package io.github.thanhlong1512.feastround.platform.security;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.thanhlong1512.feastround.platform.test.TestRealm;
import io.github.thanhlong1512.feastround.platform.testapp.TestApplication;
import java.time.Duration;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * When Keycloak hangs or is down, a request with a token that may well be valid gets 503 quickly, never a 500 and
 * never a request that hangs with Keycloak. The keys are never fetched successfully here, so none are cached.
 */
@SpringBootTest(
        classes = TestApplication.class,
        properties = {"feastround.security.jwks.connect-timeout=500ms", "feastround.security.jwks.read-timeout=500ms"})
@AutoConfigureMockMvc
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class IdentityProviderTroubleTest {

    private static final TestRealm REALM = TestRealm.start();

    @DynamicPropertySource
    static void realm(DynamicPropertyRegistry registry) {
        REALM.register(registry);
    }

    @Autowired
    MockMvcTester mvc;

    @Test
    @Order(1)
    void aKeycloakThatHangsGivesServiceUnavailableWithinTheTimeout() {
        REALM.answerAfter(Duration.ofSeconds(5));
        long started = System.nanoTime();

        MvcTestResult result = call();

        assertUnavailable(result);
        assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(3));
    }

    @Test
    @Order(2)
    void aKeycloakThatIsDownGivesServiceUnavailable() {
        REALM.stop();

        assertUnavailable(call());
    }

    private MvcTestResult call() {
        return mvc.get()
                .uri("/me")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + REALM.sign(TestRealm.manager()))
                .exchange();
    }

    private static void assertUnavailable(MvcTestResult result) {
        assertThat(result).hasStatus(503).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("FR-AUTH-003");
        assertThat(result).hasHeader("Retry-After", "10");
    }
}

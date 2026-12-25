package io.github.thanhlong1512.feastround.platform.security;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.thanhlong1512.feastround.platform.test.TestRealm;
import io.github.thanhlong1512.feastround.platform.testapp.TestApplication;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** The starter's rules, checked with real signed tokens and the real token decoder, as a service runs them. */
@SpringBootTest(classes = TestApplication.class)
@AutoConfigureMockMvc
class ResourceServerSecurityTest {

    private static final TestRealm TOKENS = TestRealm.shared();

    @DynamicPropertySource
    static void realm(DynamicPropertyRegistry registry) {
        TestRealm.shared().register(registry);
    }

    @Autowired
    MockMvcTester mvc;

    @Test
    void aRequestWithoutATokenIsUnauthenticated() {
        MvcTestResult result = mvc.get().uri("/me").exchange();

        assertUnauthenticated(result);
        assertThat(result).bodyJson().extractingPath("$.instance").isEqualTo("/me");
        assertThat(result).bodyJson().extractingPath("$.detail").isEqualTo("A valid access token is required.");
        // Spring Security 7 also points to the RFC 9728 metadata of this resource server.
        assertThat(result.getResponse().getHeader(HttpHeaders.WWW_AUTHENTICATE)).startsWith("Bearer");
    }

    @Test
    void aTokenThatIsNotAJwtIsUnauthenticated() {
        assertUnauthenticated(call("/me", "not-a-jwt"));
    }

    @Test
    void anExpiredTokenIsUnauthenticated() {
        Instant hourAgo = Instant.now().minusSeconds(3600);
        String token = TOKENS.sign(
                TestRealm.diner().issueTime(Date.from(hourAgo)).expirationTime(Date.from(hourAgo.plusSeconds(300))));

        MvcTestResult result = call("/me", token);

        assertUnauthenticated(result);
        assertThat(result.getResponse().getHeader(HttpHeaders.WWW_AUTHENTICATE)).contains("invalid_token");
    }

    @Test
    void aTokenSignedWithAnotherKeyIsUnauthenticated() {
        assertUnauthenticated(call("/me", TOKENS.signWithUnknownKey(TestRealm.diner())));
    }

    @Test
    void aTokenFromAnotherIssuerIsUnauthenticated() {
        assertUnauthenticated(call("/me", TOKENS.sign(TestRealm.diner().issuer("http://localhost:8180/realms/other"))));
    }

    @Test
    void aTokenMadeForAnotherAudienceIsUnauthenticated() {
        // An ID token, or an access token without the feastround scope, does not name the gateway.
        assertUnauthenticated(call("/me", TOKENS.sign(TestRealm.diner().audience(List.of("web-bff")))));
    }

    @Test
    void aTokenWithBrokenTenantClaimsIsUnauthenticated() {
        assertUnauthenticated(call("/me", TOKENS.sign(TestRealm.host().claim("tenant_id", "Tenant-1"))));
        assertUnauthenticated(call("/me", TOKENS.sign(TestRealm.host().claim("tenant_id", null))));
        assertUnauthenticated(call("/me", TOKENS.sign(TestRealm.host().claim("tenant_id", 42))));
    }

    @Test
    void theServiceSeesTheTenantAndTheRolesOfTheToken() {
        MvcTestResult result = call("/me", TOKENS.sign(TestRealm.host()));

        assertThat(result).hasStatusOk();
        assertThat(result).bodyJson().extractingPath("$.tenantId").isEqualTo(TestRealm.TENANT);
        assertThat(result).bodyJson().extractingPath("$.restaurantId").isEqualTo(TestRealm.RESTAURANT);
        // FACTOR_BEARER is added by Spring Security 7: the caller proved itself with a bearer token.
        assertThat(result)
                .bodyJson()
                .extractingPath("$.authorities")
                .asArray()
                .containsExactly("FACTOR_BEARER", "ROLE_DINER", "ROLE_HOST");
    }

    @Test
    void headersAndQueryParametersCannotChangeTheTenant() {
        MvcTestResult result = mvc.get()
                .uri("/me?tenant_id=99999999-9999-7999-8999-999999999999")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKENS.sign(TestRealm.diner()))
                .header("X-Tenant-Id", "99999999-9999-7999-8999-999999999999")
                .header("X-Restaurant-Id", "99999999-9999-7999-8999-999999999999")
                .exchange();

        assertThat(result).hasStatusOk();
        assertThat(result).bodyJson().extractingPath("$.tenantId").isEqualTo("none");
        assertThat(result).bodyJson().extractingPath("$.restaurantId").isEqualTo("none");
    }

    @Test
    void aRoleCheckOnAControllerAnswersForbidden() {
        MvcTestResult diner = call("/reports", TOKENS.sign(TestRealm.diner()));

        assertThat(diner).hasStatus(403).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(diner).bodyJson().extractingPath("$.code").isEqualTo("FR-AUTH-002");
        assertThat(diner.getResponse().getHeader(HttpHeaders.WWW_AUTHENTICATE)).contains("insufficient_scope");

        assertThat(call("/reports", TOKENS.sign(TestRealm.manager())))
                .hasStatusOk()
                .bodyText()
                .isEqualTo("reports of " + TestRealm.TENANT);
    }

    @Test
    void aCallerWithoutTheNeededTenancyIsForbidden() {
        // A manager belongs to a tenant but to no single restaurant.
        MvcTestResult manager = call("/counter", TOKENS.sign(TestRealm.manager()));

        assertThat(manager).hasStatus(403);
        assertThat(manager).bodyJson().extractingPath("$.code").isEqualTo("FR-AUTH-002");
        assertThat(call("/counter", TOKENS.sign(TestRealm.host()))).hasStatusOk();
    }

    @Test
    void publicPathsNeedNoToken() {
        assertThat(mvc.get().uri("/public/hello")).hasStatusOk();
        assertThat(mvc.get().uri("/menu")).hasStatusOk();
        // Only GET /menu is public.
        assertUnauthenticated(mvc.post().uri("/menu").exchange());
    }

    @Test
    void withoutAllowedOriginsNoBrowserMayCallFromElsewhere() {
        MvcTestResult preflight = mvc.options()
                .uri("/me")
                .header(HttpHeaders.ORIGIN, "http://localhost:3000")
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET")
                .exchange();

        assertThat(preflight).doesNotContainHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN);
    }

    @Test
    void anUnknownPathWithoutATokenRevealsNothing() {
        assertUnauthenticated(mvc.get().uri("/no-such-path").exchange());
    }

    private MvcTestResult call(String path, String token) {
        return mvc.get()
                .uri(path)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .exchange();
    }

    static void assertUnauthenticated(MvcTestResult result) {
        assertThat(result).hasStatus(401).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("FR-AUTH-001");
        assertThat(result).bodyJson().extractingPath("$.title").isEqualTo("Authentication required");
    }
}

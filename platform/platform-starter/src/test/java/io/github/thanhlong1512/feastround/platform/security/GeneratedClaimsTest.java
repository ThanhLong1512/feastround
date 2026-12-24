package io.github.thanhlong1512.feastround.platform.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.nimbusds.jwt.JWTClaimsSet;
import io.github.thanhlong1512.feastround.platform.testapp.TestApplication;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.UUID;
import java.util.function.Function;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * Signed tokens whose tenant and role claims take random shapes: missing, well-formed, upper case, numbers, lists,
 * objects. Whatever the shape, the service answers 200, 401 or 403, never a server error, and it accepts the token
 * exactly when the tenant claims are well-formed. The seed is fixed, so a failure can be replayed.
 */
@SpringBootTest(classes = TestApplication.class)
@AutoConfigureMockMvc
class GeneratedClaimsTest {

    private static final long SEED = 20261224L;
    private static final int TOKENS = 300;
    private static final TestTokens SIGNER = TestTokens.instance();
    private static final Pattern LOWER_CASE_UUID =
            Pattern.compile("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");
    private static final Object ABSENT = new Object();

    @DynamicPropertySource
    static void realm(DynamicPropertyRegistry registry) {
        registry.add("spring.security.oauth2.resourceserver.jwt.issuer-uri", () -> TestTokens.ISSUER);
        registry.add("spring.security.oauth2.resourceserver.jwt.jwk-set-uri", SIGNER::jwksUri);
    }

    @Autowired
    MockMvcTester mvc;

    @Test
    void anyShapeOfClaimsGetsAClientAnswerNeverAServerError() {
        SplittableRandom random = new SplittableRandom(SEED);
        for (int i = 0; i < TOKENS; i++) {
            Object tenant = tenantValue(random);
            Object restaurant = tenantValue(random);
            Object realmAccess = realmAccess(random);
            JWTClaimsSet.Builder claims = TestTokens.diner();
            set(claims, TenantClaims.TENANT_ID, tenant);
            set(claims, TenantClaims.RESTAURANT_ID, restaurant);
            set(claims, RealmRoleConverter.REALM_ACCESS, realmAccess);
            String token = SIGNER.sign(claims);
            String described = "token %d (seed %d): tenant_id=%s restaurant_id=%s realm_access=%s"
                    .formatted(i, SEED, tenant, restaurant, realmAccess);

            MvcTestResult me = call("/me", token);
            boolean wellFormed =
                    wellFormed(tenant) && wellFormed(restaurant) && (restaurant == ABSENT || tenant != ABSENT);
            assertThat(me.getResponse().getStatus()).as(described).isEqualTo(wellFormed ? 200 : 401);
            if (wellFormed && tenant != ABSENT) {
                assertThat(me)
                        .bodyJson()
                        .extractingPath("$.tenantId")
                        .as(described)
                        .isEqualTo(tenant);
            }

            assertThat(call("/reports", token).getResponse().getStatus())
                    .as(described)
                    .isIn(200, 401, 403);
        }
    }

    private MvcTestResult call(String path, String token) {
        return mvc.get()
                .uri(path)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .exchange();
    }

    private static boolean wellFormed(Object value) {
        return value == ABSENT
                || (value instanceof String text
                        && LOWER_CASE_UUID.matcher(text).matches());
    }

    private static void set(JWTClaimsSet.Builder claims, String name, Object value) {
        claims.claim(name, value == ABSENT ? null : value);
    }

    private static Object tenantValue(SplittableRandom random) {
        List<Function<SplittableRandom, Object>> shapes = List.of(
                r -> ABSENT,
                r -> ABSENT,
                r -> UUID.randomUUID().toString(),
                r -> UUID.randomUUID().toString(),
                r -> UUID.randomUUID().toString().toUpperCase(Locale.ROOT),
                r -> UUID.randomUUID().toString().replace("-", ""),
                r -> " " + UUID.randomUUID(),
                r -> "",
                r -> randomText(r),
                r -> r.nextLong(),
                r -> r.nextBoolean(),
                r -> List.of(UUID.randomUUID().toString()),
                r -> Map.of("id", UUID.randomUUID().toString()));
        return shapes.get(random.nextInt(shapes.size())).apply(random);
    }

    private static Object realmAccess(SplittableRandom random) {
        List<Function<SplittableRandom, Object>> shapes = List.of(
                r -> ABSENT,
                r -> Map.of("roles", roles(r)),
                r -> Map.of("roles", roles(r)),
                r -> Map.of("roles", "manager"),
                r -> Map.of("roles", List.of(1, true, Map.of())),
                r -> Map.of(),
                r -> "manager",
                r -> List.of("manager"));
        return shapes.get(random.nextInt(shapes.size())).apply(random);
    }

    private static List<String> roles(SplittableRandom random) {
        List<String> names =
                List.of("diner", "host", "manager", "platform-admin", "MANAGER", "admin", "offline_access");
        List<String> roles = new ArrayList<>();
        for (int i = random.nextInt(4); i > 0; i--) {
            roles.add(names.get(random.nextInt(names.size())));
        }
        return roles;
    }

    private static String randomText(SplittableRandom random) {
        StringBuilder text = new StringBuilder();
        for (int i = random.nextInt(1, 40); i > 0; i--) {
            text.append((char) random.nextInt(0x20, 0x250));
        }
        return text.toString();
    }
}

package io.github.thanhlong1512.feastround.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.thanhlong1512.feastround.platform.test.TestRealm;
import io.github.thanhlong1512.feastround.probe.ProbeService;
import java.io.IOException;
import java.io.Reader;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.Network;
import org.testcontainers.containers.startupcheck.OneShotStartupCheckStrategy;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.MountableFile;
import org.yaml.snakeyaml.Yaml;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The whole chain with the real Keycloak: the realm is loaded from {@code deploy/keycloak/realm/} by
 * keycloak-config-cli, the same way {@code make up} and the cluster do; tokens come from Keycloak; the gateway checks
 * them and passes them to a service that runs platform-starter. The image tags are read from the local Docker
 * Compose file, so this test always runs the versions that developers run.
 */
@SpringBootTest
@AutoConfigureMockMvc
class GatewayKeycloakIntegrationTest {

    private static final Path REPOSITORY = Path.of("../..");
    private static final String ADMIN = "admin";
    private static final String ADMIN_PASSWORD = "admin-password-for-tests";
    private static final String DEMO_PASSWORD = "demo-password-for-tests";

    private static Network network;
    private static GenericContainer<?> keycloak;
    private static ConfigurableApplicationContext probe;

    @DynamicPropertySource
    static void realmAndService(DynamicPropertyRegistry registry) {
        startKeycloak();
        String issuer = issuer();
        // Command-line arguments, so that they win over the starter's defaults (default properties would not).
        probe = new SpringApplicationBuilder(ProbeService.class)
                .run(
                        // Not the gateway's application.yaml: the probe is a service, not a second gateway.
                        "--spring.config.name=probe",
                        "--spring.application.name=probe-service",
                        "--server.port=0",
                        "--spring.security.oauth2.resourceserver.jwt.issuer-uri=" + issuer,
                        "--spring.security.oauth2.resourceserver.jwt.jwk-set-uri=" + issuer
                                + "/protocol/openid-connect/certs",
                        "--feastround.security.public-paths=/api/v1/payments/vnpay/ipn");
        String probeUrl = "http://127.0.0.1:" + probe.getEnvironment().getProperty("local.server.port");
        registry.add("FLOOR_URL", () -> probeUrl);
        registry.add("PAYMENT_URL", () -> probeUrl);
        registry.add("spring.security.oauth2.resourceserver.jwt.issuer-uri", () -> issuer);
        registry.add(
                "spring.security.oauth2.resourceserver.jwt.jwk-set-uri",
                () -> issuer + "/protocol/openid-connect/certs");
    }

    @AfterAll
    static void stop() {
        if (probe != null) {
            probe.close();
        }
        if (keycloak != null) {
            keycloak.stop();
        }
        if (network != null) {
            network.close();
        }
    }

    @Autowired
    MockMvcTester mvc;

    @BeforeEach
    void countFromZero() {
        ProbeService.RECEIVED.set(0);
    }

    @Test
    void aRequestWithoutATokenStopsAtTheGateway() {
        MvcTestResult result = mvc.get().uri("/api/v1/floor/me").exchange();

        assertThat(result).hasStatus(401);
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("FR-AUTH-001");
        assertThat(ProbeService.RECEIVED).hasValue(0);
    }

    @Test
    void anIdTokenIsNotAnAccessTokenForTheGateway() {
        // Its audience is the client that asked for it, not the gateway.
        assertThat(call("/api/v1/floor/me", tokens("diner").idToken())).hasStatus(401);
        assertThat(ProbeService.RECEIVED).hasValue(0);
    }

    @Test
    void aDinerCallingAManagerApiIsForbiddenByTheService() {
        MvcTestResult result = call("/api/v1/floor/reports", tokens("diner").accessToken());

        assertThat(result).hasStatus(403);
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("FR-AUTH-002");
        assertThat(ProbeService.RECEIVED).as("the service made the decision").hasValue(1);
    }

    @Test
    void aManagerGetsThroughAndTheServiceSeesTheTenantOfTheToken() {
        String token = tokens("manager").accessToken();

        assertThat(call("/api/v1/floor/reports", token))
                .hasStatusOk()
                .bodyText()
                .isEqualTo("reports of " + TestRealm.TENANT);

        MvcTestResult me = call("/api/v1/floor/me", token);
        assertThat(me).bodyJson().extractingPath("$.tenantId").isEqualTo(TestRealm.TENANT);
        assertThat(me).bodyJson().extractingPath("$.restaurantId").isEqualTo("none");
        assertThat(me).bodyJson().extractingPath("$.roles").asArray().containsExactly("ROLE_DINER", "ROLE_MANAGER");
    }

    @Test
    void aHostBelongsToTheirRestaurant() {
        MvcTestResult me = call("/api/v1/floor/me", tokens("host.q1").accessToken());

        assertThat(me).hasStatusOk();
        assertThat(me).bodyJson().extractingPath("$.tenantId").isEqualTo(TestRealm.TENANT);
        assertThat(me).bodyJson().extractingPath("$.restaurantId").isEqualTo(TestRealm.RESTAURANT);
        assertThat(me).bodyJson().extractingPath("$.roles").asArray().containsExactly("ROLE_DINER", "ROLE_HOST");
    }

    @Test
    void vnpayReachesThePaymentServiceWithoutAToken() {
        assertThat(mvc.get().uri("/api/v1/payments/vnpay/ipn?vnp_TxnRef=42"))
                .hasStatusOk()
                .bodyText()
                .isEqualTo("ipn received");
    }

    private MvcTestResult call(String path, String token) {
        return mvc.get()
                .uri(path)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .exchange();
    }

    record Tokens(String accessToken, String idToken) {}

    /** Signs a demo user in with the password grant of the local-only dev-cli client, as {@code make token} does. */
    private static Tokens tokens(String user) {
        Map<String, String> form = Map.of(
                "grant_type", "password",
                "client_id", "dev-cli",
                "scope", "openid",
                "username", user + "@demo.local",
                "password", DEMO_PASSWORD);
        String body = form.entrySet().stream()
                .map(field -> field.getKey() + "=" + URLEncoder.encode(field.getValue(), StandardCharsets.UTF_8))
                .collect(Collectors.joining("&"));
        try (HttpClient client = HttpClient.newHttpClient()) {
            HttpResponse<String> response = client.send(
                    HttpRequest.newBuilder(URI.create(issuer() + "/protocol/openid-connect/token"))
                            .header("Content-Type", "application/x-www-form-urlencoded")
                            .POST(HttpRequest.BodyPublishers.ofString(body))
                            .build(),
                    HttpResponse.BodyHandlers.ofString());
            assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
            JsonNode json = JsonMapper.shared().readTree(response.body());
            return new Tokens(
                    json.get("access_token").asString(), json.get("id_token").asString());
        } catch (IOException ex) {
            throw new IllegalStateException(ex);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(ex);
        }
    }

    /** Keycloak names the issuer after the address it is reached at, so tokens and checks use the same one. */
    private static String issuer() {
        return "http://localhost:" + keycloak.getMappedPort(8080) + "/realms/feastround";
    }

    private static void startKeycloak() {
        if (keycloak != null) {
            return;
        }
        network = Network.newNetwork();
        keycloak = new GenericContainer<>(image("keycloak"))
                .withNetwork(network)
                .withNetworkAliases("keycloak")
                .withCommand("start-dev")
                .withEnv("KC_BOOTSTRAP_ADMIN_USERNAME", ADMIN)
                .withEnv("KC_BOOTSTRAP_ADMIN_PASSWORD", ADMIN_PASSWORD)
                .withEnv("KC_HEALTH_ENABLED", "true")
                .withExposedPorts(8080, 9000)
                .waitingFor(Wait.forHttp("/health/ready").forPort(9000).withStartupTimeout(Duration.ofMinutes(3)));
        keycloak.start();

        // The shared realm, as the cluster gets it; then the local-only client and demo users.
        importRealm(
                "10-feastround.yaml",
                Map.of(
                        "IMPORT_FILES_LOCATIONS", "/config/10-feastround.yaml",
                        "KC_SMTP_HOST", "mailpit",
                        "KC_SMTP_PORT", "1025",
                        "KC_SMTP_FROM", "no-reply@feastround.test",
                        "WEB_BASE_URL", "http://localhost:3000"));
        importRealm(
                "local/20-local-only.yaml",
                Map.of(
                        "IMPORT_FILES_LOCATIONS", "/config/local/20-local-only.yaml",
                        "IMPORT_REMOTESTATE_ENABLED", "false",
                        "IMPORT_MANAGED_CLIENT", "no-delete",
                        "DEMO_USER_PASSWORD", DEMO_PASSWORD));
    }

    private static void importRealm(String file, Map<String, String> environment) {
        try (GenericContainer<?> configCli = new GenericContainer<>(image("keycloak-config"))
                .withNetwork(network)
                .withEnv("KEYCLOAK_URL", "http://keycloak:8080")
                .withEnv("KEYCLOAK_USER", ADMIN)
                .withEnv("KEYCLOAK_PASSWORD", ADMIN_PASSWORD)
                .withEnv("KEYCLOAK_AVAILABILITYCHECK_ENABLED", "true")
                .withEnv("IMPORT_VARSUBSTITUTION_ENABLED", "true")
                .withEnv(clientSecrets())
                .withEnv(environment)
                .withCopyFileToContainer(
                        MountableFile.forHostPath(
                                REPOSITORY.resolve("deploy/keycloak/realm").resolve(file)),
                        "/config/" + file)
                .withStartupCheckStrategy(new OneShotStartupCheckStrategy().withTimeout(Duration.ofMinutes(3)))) {
            configCli.start();
        }
    }

    private static Map<String, String> clientSecrets() {
        return Map.of(
                "KC_WEB_BFF_CLIENT_SECRET", "test-web-bff-secret",
                "KC_GATEWAY_CLIENT_SECRET", "test-gateway-secret",
                "KC_BOOKING_SERVICE_CLIENT_SECRET", "test-booking-secret",
                "KC_RESTAURANT_SERVICE_CLIENT_SECRET", "test-restaurant-secret",
                "KC_PAYMENT_SERVICE_CLIENT_SECRET", "test-payment-secret",
                "KC_FLOOR_SERVICE_CLIENT_SECRET", "test-floor-secret",
                "KC_NOTIFICATION_SERVICE_CLIENT_SECRET", "test-notification-secret");
    }

    /** The image of a Compose service in deploy/local/docker-compose.yml. */
    private static String image(String service) {
        try (Reader reader = Files.newBufferedReader(REPOSITORY.resolve("deploy/local/docker-compose.yml"))) {
            Map<?, ?> compose = new Yaml().load(reader);
            return (String) ((Map<?, ?>) ((Map<?, ?>) compose.get("services")).get(service)).get("image");
        } catch (IOException ex) {
            throw new IllegalStateException(ex);
        }
    }
}

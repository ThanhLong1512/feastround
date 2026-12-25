package io.github.thanhlong1512.feastround.platform.test;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;
import org.springframework.test.context.DynamicPropertyRegistry;

/**
 * Plays the part of Keycloak in tests: it publishes a JWKS over HTTP, as the {@code feastround} realm does, and
 * signs access tokens shaped like the ones the realm issues. The application under test checks them with its real
 * decoder: signature, expiry, issuer, audience and tenant claims.
 *
 * <pre>{@code
 * @DynamicPropertySource
 * static void realm(DynamicPropertyRegistry registry) {
 *     TestRealm.shared().register(registry);
 * }
 *
 * mvc.get().uri("/api/v1/...").header("Authorization", "Bearer " + TestRealm.shared().sign(TestRealm.manager()));
 * }</pre>
 */
public final class TestRealm {

    public static final String ISSUER = "http://localhost:8180/realms/feastround";
    /** The tenant and the restaurant of the demo users of the local realm. */
    public static final String TENANT = "01940000-0000-7000-8000-000000000001";

    public static final String RESTAURANT = "01940000-0000-7000-8000-000000000101";

    private static final TestRealm SHARED = start();

    private final RSAKey key;
    private final RSAKey otherKey;
    private final HttpServer server;
    private volatile Duration delay = Duration.ZERO;

    private TestRealm(RSAKey key, RSAKey otherKey, HttpServer server) {
        this.key = key;
        this.otherKey = otherKey;
        this.server = server;
    }

    /** One realm for the whole test run; never stopped. */
    public static TestRealm shared() {
        return SHARED;
    }

    /** A realm of its own, for a test that slows it down or stops it. */
    public static TestRealm start() {
        try {
            RSAKey key = new RSAKeyGenerator(2048).keyID("realm-key").generate();
            RSAKey otherKey = new RSAKeyGenerator(2048).keyID("realm-key").generate();
            byte[] jwks = new JWKSet(key.toPublicJWK()).toString().getBytes(StandardCharsets.UTF_8);
            HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
            TestRealm realm = new TestRealm(key, otherKey, server);
            server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
            server.createContext("/certs", exchange -> {
                try {
                    Thread.sleep(realm.delay);
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                }
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, jwks.length);
                try (OutputStream body = exchange.getResponseBody()) {
                    body.write(jwks);
                }
            });
            server.start();
            return realm;
        } catch (JOSEException | IOException ex) {
            throw new IllegalStateException(ex);
        }
    }

    /** Points the application at this realm. */
    public void register(DynamicPropertyRegistry registry) {
        registry.add("spring.security.oauth2.resourceserver.jwt.issuer-uri", () -> ISSUER);
        registry.add("spring.security.oauth2.resourceserver.jwt.jwk-set-uri", this::jwksUri);
    }

    public String jwksUri() {
        return "http://127.0.0.1:" + server.getAddress().getPort() + "/certs";
    }

    /** Every request for the keys waits this long before it is answered, like a Keycloak in trouble. */
    public void answerAfter(Duration delay) {
        this.delay = delay;
    }

    /** Stops answering: connections are refused, like a Keycloak that is down. */
    public void stop() {
        server.stop(0);
    }

    /** Claims of a valid access token for a diner; change them with {@link JWTClaimsSet.Builder#claim}. */
    public static JWTClaimsSet.Builder diner() {
        Instant now = Instant.now();
        return new JWTClaimsSet.Builder()
                .issuer(ISSUER)
                .audience(List.of("gateway", "account"))
                .subject(UUID.randomUUID().toString())
                .issueTime(Date.from(now))
                .expirationTime(Date.from(now.plus(Duration.ofMinutes(5))))
                .claim("azp", "web-bff")
                .claim("realm_access", Map.of("roles", List.of("default-roles-feastround", "offline_access", "diner")));
    }

    public static JWTClaimsSet.Builder host() {
        return diner().claim("realm_access", Map.of("roles", List.of("diner", "host")))
                .claim("tenant_id", TENANT)
                .claim("restaurant_id", RESTAURANT);
    }

    public static JWTClaimsSet.Builder manager() {
        return diner().claim("realm_access", Map.of("roles", List.of("diner", "manager")))
                .claim("tenant_id", TENANT);
    }

    /** A token that expired an hour ago. */
    public static JWTClaimsSet.Builder expired(JWTClaimsSet.Builder claims) {
        Instant hourAgo = Instant.now().minus(Duration.ofHours(1));
        return claims.issueTime(Date.from(hourAgo)).expirationTime(Date.from(hourAgo.plus(Duration.ofMinutes(5))));
    }

    public String sign(JWTClaimsSet.Builder claims) {
        return sign(claims, key);
    }

    /** Signed with a key the realm never published. */
    public String signWithUnknownKey(JWTClaimsSet.Builder claims) {
        return sign(claims, otherKey);
    }

    private static String sign(JWTClaimsSet.Builder claims, RSAKey key) {
        try {
            SignedJWT jwt = new SignedJWT(
                    new JWSHeader.Builder(JWSAlgorithm.RS256)
                            .keyID(key.getKeyID())
                            .build(),
                    claims.build());
            jwt.sign(new RSASSASigner(key));
            return jwt.serialize();
        } catch (JOSEException ex) {
            throw new IllegalStateException(ex);
        }
    }
}

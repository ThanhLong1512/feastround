package io.github.thanhlong1512.feastround.platform.security;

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

/**
 * Plays the part of Keycloak in tests: it publishes a JWKS over HTTP, as the realm does, and signs access tokens
 * shaped like the ones the feastround realm issues. The service under test checks them with its real decoder.
 */
final class TestTokens {

    static final String ISSUER = "http://localhost:8180/realms/feastround";
    static final String TENANT = "01940000-0000-7000-8000-000000000001";
    static final String RESTAURANT = "01940000-0000-7000-8000-000000000101";

    private static final TestTokens INSTANCE = start();

    private final RSAKey key;
    private final RSAKey otherKey;
    private final String jwksUri;

    private TestTokens(RSAKey key, RSAKey otherKey, String jwksUri) {
        this.key = key;
        this.otherKey = otherKey;
        this.jwksUri = jwksUri;
    }

    static TestTokens instance() {
        return INSTANCE;
    }

    String jwksUri() {
        return jwksUri;
    }

    /** Claims of a valid access token for a diner; change them with {@link JWTClaimsSet.Builder#claim}. */
    static JWTClaimsSet.Builder diner() {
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

    static JWTClaimsSet.Builder host() {
        return diner().claim("realm_access", Map.of("roles", List.of("diner", "host")))
                .claim("tenant_id", TENANT)
                .claim("restaurant_id", RESTAURANT);
    }

    static JWTClaimsSet.Builder manager() {
        return diner().claim("realm_access", Map.of("roles", List.of("diner", "manager")))
                .claim("tenant_id", TENANT);
    }

    String sign(JWTClaimsSet.Builder claims) {
        return sign(claims, key);
    }

    /** Signed with a key the realm never published. */
    String signWithUnknownKey(JWTClaimsSet.Builder claims) {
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

    private static TestTokens start() {
        try {
            RSAKey key = new RSAKeyGenerator(2048).keyID("realm-key").generate();
            RSAKey otherKey = new RSAKeyGenerator(2048).keyID("realm-key").generate();
            byte[] jwks = new JWKSet(key.toPublicJWK()).toString().getBytes(StandardCharsets.UTF_8);
            HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
            server.createContext("/certs", exchange -> {
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, jwks.length);
                try (OutputStream body = exchange.getResponseBody()) {
                    body.write(jwks);
                }
            });
            server.start();
            return new TestTokens(
                    key, otherKey, "http://127.0.0.1:" + server.getAddress().getPort() + "/certs");
        } catch (JOSEException | IOException ex) {
            throw new IllegalStateException(ex);
        }
    }
}

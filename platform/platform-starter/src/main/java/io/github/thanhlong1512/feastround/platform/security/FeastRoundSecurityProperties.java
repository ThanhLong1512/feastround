package io.github.thanhlong1512.feastround.platform.security;

import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Settings of the starter's security rules.
 *
 * @param publicPaths paths that need no token, as {@code /path/**} for any method or {@code GET /path/**} for one
 *     method; for example the payment notifications that VNPay sends
 * @param cors which browser origins may call this application directly
 * @param jwks how long to wait for Keycloak when fetching its signing keys
 */
@ConfigurationProperties("feastround.security")
public record FeastRoundSecurityProperties(
        @DefaultValue List<String> publicPaths,
        @DefaultValue Cors cors,
        @DefaultValue Jwks jwks) {

    /**
     * @param allowedOrigins exact origins such as {@code http://localhost:3000}; empty, the default, allows none
     */
    public record Cors(@DefaultValue List<String> allowedOrigins) {}

    /**
     * Without a limit, a Keycloak that hangs would hang every request that brings a new token.
     *
     * @param connectTimeout to open the connection
     * @param readTimeout to receive the keys
     */
    public record Jwks(
            @DefaultValue("2s") Duration connectTimeout,
            @DefaultValue("2s") Duration readTimeout) {}
}

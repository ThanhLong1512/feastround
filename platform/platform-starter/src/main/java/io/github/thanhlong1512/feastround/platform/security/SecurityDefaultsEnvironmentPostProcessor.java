package io.github.thanhlong1512.feastround.platform.security;

import java.util.Map;
import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;
import org.springframework.util.ClassUtils;

/**
 * Where tokens come from and whom they must be for, the same in every service:
 *
 * <ul>
 *   <li>the issuer is the {@code feastround} realm of the local Keycloak ({@code KEYCLOAK_PORT}, 8180 by default);
 *   <li>the signing keys are read from the realm's JWKS endpoint when the first token arrives, so a service starts
 *       even while Keycloak is down;
 *   <li>the audience must contain {@code gateway}: a token made for another client is refused.
 * </ul>
 *
 * <p>The defaults have the lowest precedence; a cluster sets {@code SPRING_SECURITY_OAUTH2_RESOURCESERVER_JWT_*}.
 */
public class SecurityDefaultsEnvironmentPostProcessor implements EnvironmentPostProcessor, Ordered {

    static final String SOURCE_NAME = "feastroundSecurityDefaults";
    private static final String JWT = "spring.security.oauth2.resourceserver.jwt.";
    private static final String RESOURCE_SERVER =
            "org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken";

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        if (!ClassUtils.isPresent(RESOURCE_SERVER, application.getClassLoader())) {
            return;
        }
        environment
                .getPropertySources()
                .addLast(new MapPropertySource(
                        SOURCE_NAME,
                        Map.of(
                                JWT + "issuer-uri", "http://localhost:${KEYCLOAK_PORT:8180}/realms/feastround",
                                JWT + "jwk-set-uri", "${" + JWT + "issuer-uri}/protocol/openid-connect/certs",
                                JWT + "audiences", "gateway")));
    }

    @Override
    public int getOrder() {
        return Ordered.LOWEST_PRECEDENCE;
    }
}

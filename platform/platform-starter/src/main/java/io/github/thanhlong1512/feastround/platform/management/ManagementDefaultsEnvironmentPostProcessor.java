package io.github.thanhlong1512.feastround.platform.management;

import java.util.Map;
import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

/**
 * The same operational endpoints in every service, without repeating them in each {@code application.yaml}:
 *
 * <ul>
 *   <li>{@code /actuator/health} with the {@code liveness} and {@code readiness} groups that Kubernetes probes use;
 *   <li>{@code /actuator/info} with the build version and the git commit, so a running pod tells which code it is;
 *   <li>{@code /actuator/prometheus}, every metric tagged with {@code application}, so dashboards can tell the
 *       services apart.
 * </ul>
 *
 * <p>The defaults have the lowest precedence: a service or an environment can still override any of them.
 */
public class ManagementDefaultsEnvironmentPostProcessor implements EnvironmentPostProcessor, Ordered {

    static final String SOURCE_NAME = "feastroundManagementDefaults";

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        environment
                .getPropertySources()
                .addLast(new MapPropertySource(
                        SOURCE_NAME,
                        Map.of(
                                "management.endpoints.web.exposure.include", "health,info,prometheus",
                                "management.endpoint.health.probes.enabled", "true",
                                "management.info.java.enabled", "true",
                                "management.info.git.mode", "simple",
                                "management.metrics.tags.application", "${spring.application.name}")));
    }

    @Override
    public int getOrder() {
        return Ordered.LOWEST_PRECEDENCE;
    }
}

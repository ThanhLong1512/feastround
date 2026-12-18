package io.github.thanhlong1512.feastround.platform.logging;

import java.util.Map;
import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

/**
 * Makes console logs JSON in the Elastic Common Schema (ECS) format, with the trace and span ids that Spring Boot
 * puts in the MDC. The defaults have the lowest precedence: a service or an environment can still override them,
 * for example {@code LOGGING_STRUCTURED_FORMAT_CONSOLE=} for plain text while debugging.
 */
public class JsonLoggingEnvironmentPostProcessor implements EnvironmentPostProcessor, Ordered {

    static final String SOURCE_NAME = "feastroundLoggingDefaults";

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        environment
                .getPropertySources()
                .addLast(new MapPropertySource(SOURCE_NAME, Map.of("logging.structured.format.console", "ecs")));
    }

    @Override
    public int getOrder() {
        return Ordered.LOWEST_PRECEDENCE;
    }
}

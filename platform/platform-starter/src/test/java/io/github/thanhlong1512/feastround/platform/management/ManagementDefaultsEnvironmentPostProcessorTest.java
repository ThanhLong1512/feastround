package io.github.thanhlong1512.feastround.platform.management;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;

/** The endpoints themselves are checked in every service by {@code ServiceBaselineTests} from platform-test. */
class ManagementDefaultsEnvironmentPostProcessorTest {

    private final ManagementDefaultsEnvironmentPostProcessor processor =
            new ManagementDefaultsEnvironmentPostProcessor();

    @Test
    void exposesHealthInfoAndPrometheusAndTagsMetricsWithTheApplicationName() {
        StandardEnvironment environment = environmentWith(Map.of("spring.application.name", "floor-service"));

        processor.postProcessEnvironment(environment, new SpringApplication());

        assertThat(environment.getProperty("management.endpoints.web.exposure.include"))
                .isEqualTo("health,info,prometheus");
        assertThat(environment.getProperty("management.endpoint.health.probes.enabled"))
                .isEqualTo("true");
        assertThat(environment.getProperty("management.metrics.tags.application"))
                .isEqualTo("floor-service");
    }

    @Test
    void aServiceCanStillOverrideTheDefaults() {
        StandardEnvironment environment =
                environmentWith(Map.of("management.endpoints.web.exposure.include", "health"));

        processor.postProcessEnvironment(environment, new SpringApplication());

        assertThat(environment.getProperty("management.endpoints.web.exposure.include"))
                .isEqualTo("health");
    }

    private static StandardEnvironment environmentWith(Map<String, Object> properties) {
        StandardEnvironment environment = new StandardEnvironment();
        environment.getPropertySources().addFirst(new MapPropertySource("service", properties));
        return environment;
    }
}

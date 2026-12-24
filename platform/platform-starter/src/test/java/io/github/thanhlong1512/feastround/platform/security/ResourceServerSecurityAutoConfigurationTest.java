package io.github.thanhlong1512.feastround.platform.security;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.thanhlong1512.feastround.platform.testapp.TestApplication;
import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;

class ResourceServerSecurityAutoConfigurationTest {

    @Test
    void theStarterChainIsTheOnlyChain() {
        try (ConfigurableApplicationContext context = start(TestApplication.class)) {
            assertThat(context.getBeansOfType(SecurityFilterChain.class))
                    .containsOnlyKeys("feastRoundSecurityFilterChain");
        }
    }

    @Test
    void stepsAsideForTheChainOfTheService() {
        try (ConfigurableApplicationContext context = start(TestApplication.class, OwnChain.class)) {
            assertThat(context.getBeansOfType(SecurityFilterChain.class)).containsOnlyKeys("ownChain");
        }
    }

    @Test
    void defaultsPointAtTheLocalRealmAndTheGatewayAudience() {
        StandardEnvironment environment = new StandardEnvironment();
        new SecurityDefaultsEnvironmentPostProcessor().postProcessEnvironment(environment, new SpringApplication());

        assertThat(environment.getProperty("spring.security.oauth2.resourceserver.jwt.issuer-uri"))
                .matches("http://localhost:\\d+/realms/feastround");
        assertThat(environment.getProperty("spring.security.oauth2.resourceserver.jwt.jwk-set-uri"))
                .endsWith("/realms/feastround/protocol/openid-connect/certs");
        assertThat(environment.getProperty("spring.security.oauth2.resourceserver.jwt.audiences"))
                .isEqualTo("gateway");
        assertThat(environment.getPropertySources().stream().toList().getLast().getName())
                .as("the defaults must not win over the configuration of a service")
                .isEqualTo(SecurityDefaultsEnvironmentPostProcessor.SOURCE_NAME);
    }

    private static ConfigurableApplicationContext start(Class<?>... sources) {
        return new SpringApplicationBuilder(sources)
                .web(WebApplicationType.SERVLET)
                .properties("server.port=0")
                .run();
    }

    @Configuration(proxyBeanMethods = false)
    static class OwnChain {

        @Bean
        SecurityFilterChain ownChain(HttpSecurity http) throws Exception {
            return http.authorizeHttpRequests(requests -> requests.anyRequest().permitAll())
                    .build();
        }
    }
}

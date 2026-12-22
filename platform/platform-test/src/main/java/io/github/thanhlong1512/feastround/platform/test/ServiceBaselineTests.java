package io.github.thanhlong1512.feastround.platform.test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.micrometer.metrics.test.autoconfigure.AutoConfigureMetrics;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

/**
 * What every service must prove before it gets any feature code: it starts against PostgreSQL set up exactly like
 * local development, runs with least-privilege database roles, and exposes the operational endpoints.
 *
 * <p>A service extends this class once and points it at its own database:
 *
 * <pre>{@code
 * class FloorServiceIntegrationTest extends ServiceBaselineTests {
 *
 *     @DynamicPropertySource
 *     static void database(DynamicPropertyRegistry registry) {
 *         ServicePostgres.forService("floor").register(registry);
 *     }
 *
 *     FloorServiceIntegrationTest() {
 *         super("floor");
 *     }
 * }
 * }</pre>
 */
@SpringBootTest
@AutoConfigureMockMvc
@AutoConfigureMetrics
public abstract class ServiceBaselineTests {

    private final String service;

    @Autowired
    protected JdbcClient jdbc;

    @Autowired
    protected MockMvcTester mvc;

    /** @param service the short name: {@code booking} for booking-service, its database and its schema. */
    protected ServiceBaselineTests(String service) {
        this.service = service;
    }

    @Test
    void flywayMigratedTheSchemaAsTheMigratorRole() {
        String installedBy = jdbc.sql("select installed_by from flyway_schema_history where version = '1'")
                .query(String.class)
                .single();

        assertThat(installedBy).isEqualTo(service + "_migrator");
    }

    @Test
    void theServiceRunsAsTheAppRoleWhichOwnsNothing() {
        assertThat(jdbc.sql("select current_user").query(String.class).single()).isEqualTo(service + "_app");
        assertThat(jdbc.sql("select nspowner::regrole::text from pg_namespace where nspname = :schema")
                        .param("schema", service)
                        .query(String.class)
                        .single())
                .isEqualTo(service + "_migrator");
        assertThat(jdbc.sql("select rolbypassrls from pg_roles where rolname = current_user")
                        .query(Boolean.class)
                        .single())
                .isFalse();
    }

    @Test
    void theServiceCannotChangeTheSchema() {
        assertThatThrownBy(() -> jdbc.sql("create table not_allowed (id int)").update())
                .isInstanceOf(DataAccessException.class)
                .rootCause()
                .hasMessageContaining("permission denied for schema " + service);
    }

    @Test
    void livenessAndReadinessAreUp() {
        for (String probe : new String[] {"liveness", "readiness"}) {
            assertThat(mvc.get().uri("/actuator/health/" + probe))
                    .hasStatusOk()
                    .bodyJson()
                    .extractingPath("$.status")
                    .isEqualTo("UP");
        }
    }

    @Test
    void infoTellsTheVersionAndTheCommit() {
        var info = assertThat(mvc.get().uri("/actuator/info")).hasStatusOk().bodyJson();

        info.extractingPath("$.build.artifact").isEqualTo(service + "-service");
        info.extractingPath("$.build.version").asString().isNotBlank();
        info.extractingPath("$.git.commit.id").asString().matches("[0-9a-f]{7,40}");
    }

    @Test
    void prometheusMetricsAreTaggedWithTheApplication() {
        assertThat(mvc.get().uri("/actuator/prometheus"))
                .hasStatusOk()
                .bodyText()
                .contains("jvm_threads_live_threads{application=\"" + service + "-service\"");
    }
}

package io.github.thanhlong1512.feastround.platform.test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * What every service must prove before it gets any feature code: it starts against PostgreSQL set up exactly like
 * local development, runs with least-privilege database roles, refuses API calls without a token, and passes the
 * {@link OperationsBaselineTests}.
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
public abstract class ServiceBaselineTests extends OperationsBaselineTests {

    @Autowired
    protected JdbcClient jdbc;

    /** @param service the short name: {@code booking} for booking-service, its database and its schema. */
    protected ServiceBaselineTests(String service) {
        super(service);
    }

    @Test
    void theApiRefusesACallWithoutAToken() {
        // The operational endpoints stay open: OperationsBaselineTests calls them without a token.
        var result = assertThat(mvc.get().uri("/api/v1/baseline-check"));

        result.hasStatus(401);
        result.bodyJson().extractingPath("$.code").isEqualTo("FR-AUTH-001");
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
}

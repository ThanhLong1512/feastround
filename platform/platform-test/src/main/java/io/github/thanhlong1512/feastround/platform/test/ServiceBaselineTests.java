package io.github.thanhlong1512.feastround.platform.test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * What every service must prove before it gets any feature code: it starts against PostgreSQL set up exactly like
 * local development, runs with least-privilege database roles, protects every tenant's rows with forced row-level
 * security, refuses API calls without a token, and passes the {@link OperationsBaselineTests}.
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

    @Autowired
    private PlatformTransactionManager transactionManager;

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

    /**
     * ADR-0004: a table with a {@code tenant_id} column must have row-level security enabled and forced, so that a
     * forgotten filter returns no rows instead of another tenant's. A new migration that forgets it fails here, before
     * any data exists.
     */
    @Test
    void everyTableWithATenantIdHasForcedRowLevelSecurity() {
        var unprotected =
                jdbc.sql("""
                        select c.relname
                        from pg_class c
                        join pg_namespace n on n.oid = c.relnamespace
                        join pg_attribute a on a.attrelid = c.oid and a.attname = 'tenant_id' and not a.attisdropped
                        where n.nspname = :schema and c.relkind in ('r', 'p')
                          and not (c.relrowsecurity and c.relforcerowsecurity)
                        order by 1
                        """).param("schema", service).query(String.class).list();

        assertThat(unprotected)
                .as("tables with tenant_id but without enabled and forced RLS")
                .isEmpty();
    }

    /**
     * ADR-0004: the platform starter's transaction manager sets {@code app.tenant_id} at the start of every
     * transaction, to the caller's tenant or, as here outside a request, to the empty string. A service that replaced
     * the manager, or a database without the starter's one, would read {@code null} here: no tenant would ever be set,
     * and staff would see none of their own rows.
     */
    @Test
    void everyTransactionStartsWithTheTenantSetByThePlatform() {
        String insideATransaction = new TransactionTemplate(transactionManager)
                .execute(status -> jdbc.sql("select current_setting('app.tenant_id', true)")
                        .query(String.class)
                        .optional()
                        .orElse(null));

        assertThat(insideATransaction)
                .as("app.tenant_id inside a transaction without a tenant")
                .isEmpty();
    }
}

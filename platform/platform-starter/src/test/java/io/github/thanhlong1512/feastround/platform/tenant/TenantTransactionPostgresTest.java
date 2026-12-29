package io.github.thanhlong1512.feastround.platform.tenant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.zaxxer.hikari.HikariDataSource;
import io.github.thanhlong1512.feastround.platform.test.ServicePostgres;
import java.sql.DriverManager;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * {@link TenantTransactionManager} against PostgreSQL with the roles of a real service and a table protected like
 * ADR-0004 asks. The pool has one connection, so every transaction reuses the connection of the one before it: the
 * place where a tenant could leak into the next request.
 */
class TenantTransactionPostgresTest {

    private static final UUID A = UUID.fromString("01940000-0000-7000-8000-00000000000a");
    private static final UUID B = UUID.fromString("01940000-0000-7000-8000-00000000000b");

    private static HikariDataSource pool;
    private static JdbcClient jdbc;
    private static TransactionTemplate transactions;

    @BeforeAll
    static void protectedTable() throws Exception {
        var postgres = ServicePostgres.forService("tenancy");
        try (var migrator = DriverManager.getConnection(
                        postgres.jdbcUrl(), "tenancy_migrator", ServicePostgres.MIGRATOR_PASSWORD);
                var ddl = migrator.createStatement()) {
            ddl.execute("""
                    create table note (id int primary key, tenant_id uuid not null, body text not null);
                    alter table note enable row level security;
                    alter table note force row level security;
                    create policy tenant_isolation on note
                      using (tenant_id = nullif(current_setting('app.tenant_id', true), '')::uuid)
                      with check (tenant_id = nullif(current_setting('app.tenant_id', true), '')::uuid);
                    """);
        }
        pool = new HikariDataSource();
        pool.setJdbcUrl(postgres.jdbcUrl());
        pool.setUsername("tenancy_app");
        pool.setPassword(ServicePostgres.APP_PASSWORD);
        pool.setMaximumPoolSize(1);
        jdbc = JdbcClient.create(pool);
        transactions = new TransactionTemplate(new TenantTransactionManager(pool));

        as(A, () -> insert(1, A, "a"));
        as(B, () -> insert(2, B, "b"));
    }

    @AfterAll
    static void close() {
        pool.close();
    }

    @Test
    void eachTenantSeesOnlyItsOwnRows() {
        assertThat(as(A, () -> bodies())).containsExactly("a");
        assertThat(as(B, () -> bodies())).containsExactly("b");
    }

    @Test
    void withoutATenantNothingIsVisible() {
        assertThat(as(null, () -> bodies())).isEmpty();
        List<String> outsideARequest = transactions.execute(status -> bodies());
        assertThat(outsideARequest).isEmpty();
    }

    @Test
    void theTenantDoesNotSurviveIntoTheNextTransactionOnTheSameConnection() {
        int connectionOfA = as(A, () -> backendPid());

        int connectionAfter = as(null, () -> backendPid());
        List<String> seenAfter = as(null, () -> bodies());

        assertThat(connectionAfter).as("one pooled connection").isEqualTo(connectionOfA);
        assertThat(seenAfter).isEmpty();
        // Outside any transaction too: the value reads back empty, and the policy matches nothing.
        assertThat(jdbc.sql("select current_setting('app.tenant_id', true)")
                        .query(String.class)
                        .single())
                .isEmpty();
        assertThat(bodies()).isEmpty();
    }

    @Test
    void aTenantCannotWriteRowsOfAnotherTenant() {
        assertThatThrownBy(() -> as(A, () -> insert(3, B, "planted")))
                .isInstanceOf(DataAccessException.class)
                .rootCause()
                .hasMessageContaining("row-level security");
        assertThat(as(
                        A,
                        () -> jdbc.sql("update note set body = 'changed' where id = 2")
                                .update()))
                .isZero();
        assertThat(as(B, () -> bodies())).containsExactly("b");
    }

    @Test
    void aNewInnerTransactionGetsTheTenantToo() {
        // The inner transaction needs a second connection while the outer one holds the first.
        try (var twoConnections = new HikariDataSource()) {
            twoConnections.setJdbcUrl(pool.getJdbcUrl());
            twoConnections.setUsername(pool.getUsername());
            twoConnections.setPassword(pool.getPassword());
            twoConnections.setMaximumPoolSize(2);
            var manager = new TenantTransactionManager(twoConnections);
            var outer = new TransactionTemplate(manager);
            var inner = new TransactionTemplate(manager);
            inner.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            var client = JdbcClient.create(twoConnections);

            List<String> seenInside = TenantContext.callAs(
                    new Tenancy(A, null),
                    () -> outer.execute(o -> inner.execute(i -> client.sql("select body from note order by id")
                            .query(String.class)
                            .list())));

            assertThat(seenInside).containsExactly("a");
        }
    }

    private static <T> T as(UUID tenant, java.util.function.Supplier<T> work) {
        return TenantContext.callAs(new Tenancy(tenant, null), () -> transactions.execute(status -> work.get()));
    }

    private static int insert(int id, UUID tenant, String body) {
        return jdbc.sql("insert into note (id, tenant_id, body) values (:id, :tenant, :body)")
                .param("id", id)
                .param("tenant", tenant)
                .param("body", body)
                .update();
    }

    private static List<String> bodies() {
        return jdbc.sql("select body from note order by id").query(String.class).list();
    }

    private static int backendPid() {
        return jdbc.sql("select pg_backend_pid()").query(Integer.class).single();
    }
}

package io.github.thanhlong1512.feastround.platform.tenant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.jdbc.autoconfigure.DataSourceTransactionManagerAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.transaction.autoconfigure.TransactionAutoConfiguration;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.transaction.TransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

class TenantTransactionManagerTest {

    private static final UUID TENANT = UUID.fromString("01940000-0000-7000-8000-000000000001");
    private static final String SET_TENANT = "select set_config('app.tenant_id', ?, true)";

    private final DataSource dataSource = mock(DataSource.class);
    private final Connection connection = mock(Connection.class);
    private final PreparedStatement statement = mock(PreparedStatement.class);

    @BeforeEach
    void connection() throws Exception {
        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.getAutoCommit()).thenReturn(true);
        when(connection.prepareStatement(SET_TENANT)).thenReturn(statement);
    }

    @Test
    void everyTransactionStartsBySettingTheTenantOfTheCaller() throws Exception {
        var transactions = new TransactionTemplate(new TenantTransactionManager(dataSource));

        TenantContext.callAs(new Tenancy(TENANT, null), () -> transactions.execute(status -> null));

        var order = inOrder(connection, statement);
        order.verify(connection).setAutoCommit(false);
        order.verify(statement).setString(1, TENANT.toString());
        order.verify(statement).execute();
        order.verify(statement).close();
        order.verify(connection).commit();
    }

    @Test
    void aCallerWithoutATenantGetsAnEmptySettingSoPoliciesMatchNoTenantRows() throws Exception {
        var transactions = new TransactionTemplate(new TenantTransactionManager(dataSource));

        TenantContext.callAs(Tenancy.NONE, () -> transactions.execute(status -> null));

        verify(statement).setString(1, "");
        verify(statement).execute();
    }

    @Test
    void outsideARequestThereIsNoTenantEither() throws Exception {
        new TransactionTemplate(new TenantTransactionManager(dataSource)).execute(status -> null);

        verify(statement).setString(1, "");
        verify(statement, never()).setString(1, TENANT.toString());
    }

    @Test
    void aFailureToSetTheTenantFailsTheTransactionBeforeAnyStatementRuns() throws Exception {
        when(statement.execute()).thenThrow(new SQLException("boom"));
        var transactions = new TransactionTemplate(new TenantTransactionManager(dataSource));
        var ran = new boolean[1];

        assertThatThrownBy(() -> TenantContext.callAs(
                        new Tenancy(TENANT, null), () -> transactions.execute(status -> ran[0] = true)))
                .hasRootCauseMessage("boom");

        assertThat(ran[0]).isFalse();
        verify(connection, never()).commit();
    }

    // Auto-configuration

    private final ApplicationContextRunner contexts = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(
                    TenantTransactionAutoConfiguration.class,
                    DataSourceTransactionManagerAutoConfiguration.class,
                    TransactionAutoConfiguration.class));

    @Test
    void aServiceWithADatabaseGetsTheTenantAwareManagerInsteadOfSpringBootsDefault() {
        contexts.withBean(DataSource.class, () -> dataSource)
                .run(context -> assertThat(context)
                        .getBean(TransactionManager.class)
                        .isExactlyInstanceOf(TenantTransactionManager.class));
    }

    @Test
    void aServiceWithoutADatabaseGetsNoTransactionManager() {
        contexts.run(context -> assertThat(context).doesNotHaveBean(TransactionManager.class));
    }

    @Test
    void aTransactionManagerAServiceDefinesItselfIsKept() {
        contexts.withBean(DataSource.class, () -> dataSource)
                .withBean("custom", JdbcTransactionManager.class, () -> new JdbcTransactionManager(dataSource))
                .run(context -> assertThat(context)
                        .getBean(TransactionManager.class)
                        .isExactlyInstanceOf(JdbcTransactionManager.class));
    }
}

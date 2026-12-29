package io.github.thanhlong1512.feastround.platform.tenant;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.UUID;
import javax.sql.DataSource;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.transaction.TransactionDefinition;

/**
 * A JDBC transaction manager that tells PostgreSQL whose data the transaction may touch (ADR-0004). The first
 * statement of every transaction sets {@value #TENANT_SETTING} to the tenant of {@link TenantContext}, or to the empty
 * string when the caller belongs to no tenant. Row-level security policies read it back with
 * {@code NULLIF(current_setting('app.tenant_id', true), '')::uuid}.
 *
 * <p>The value is local to the transaction ({@code set_config(..., true)}): it ends at commit or rollback, so it can
 * never leak into the next request that borrows the same pooled connection. Services do not set it themselves.
 */
public class TenantTransactionManager extends JdbcTransactionManager {

    /** The PostgreSQL setting the row-level security policies read. */
    public static final String TENANT_SETTING = "app.tenant_id";

    private static final String SET_TENANT = "select set_config('" + TENANT_SETTING + "', ?, true)";

    public TenantTransactionManager(DataSource dataSource) {
        super(dataSource);
    }

    @Override
    protected void prepareTransactionalConnection(Connection connection, TransactionDefinition definition)
            throws SQLException {
        super.prepareTransactionalConnection(connection, definition);
        try (var statement = connection.prepareStatement(SET_TENANT)) {
            statement.setString(1, TenantContext.tenantId().map(UUID::toString).orElse(""));
            statement.execute();
        }
    }
}

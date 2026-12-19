package io.github.thanhlong1512.feastround.booking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.thanhlong1512.feastround.platform.test.ServicePostgres;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

/** Starts the whole service against PostgreSQL set up exactly like local development. */
@SpringBootTest
@AutoConfigureMockMvc
class BookingServiceIntegrationTest {

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        ServicePostgres.forService("booking").register(registry);
    }

    @Autowired
    JdbcClient jdbc;

    @Autowired
    MockMvcTester mvc;

    @Test
    void flywayMigratedTheSchemaAsTheMigratorRole() {
        String installedBy = jdbc.sql("select installed_by from booking.flyway_schema_history where version = '1'")
                .query(String.class)
                .single();

        assertThat(installedBy).isEqualTo("booking_migrator");
    }

    @Test
    void theServiceRunsAsTheAppRoleWhichOwnsNothing() {
        assertThat(jdbc.sql("select current_user").query(String.class).single()).isEqualTo("booking_app");
        assertThat(jdbc.sql("select nspowner::regrole::text from pg_namespace where nspname = 'booking'")
                        .query(String.class)
                        .single())
                .isEqualTo("booking_migrator");
        assertThat(jdbc.sql("select rolbypassrls from pg_roles where rolname = current_user")
                        .query(Boolean.class)
                        .single())
                .isFalse();
    }

    @Test
    void theServiceCannotChangeTheSchema() {
        assertThatThrownBy(() ->
                        jdbc.sql("create table booking.not_allowed (id int)").update())
                .isInstanceOf(DataAccessException.class)
                .rootCause()
                .hasMessageContaining("permission denied for schema booking");
    }

    @Test
    void healthIsUp() {
        assertThat(mvc.get().uri("/actuator/health/readiness"))
                .hasStatusOk()
                .bodyJson()
                .extractingPath("$.status")
                .isEqualTo("UP");
    }
}

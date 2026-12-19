package io.github.thanhlong1512.feastround.platform.test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.MountableFile;

/**
 * A PostgreSQL container set up exactly like local development: same image as {@code deploy/local/docker-compose.yml}
 * and the same init script, so the service gets its own database, a {@code <service>_migrator} role that runs Flyway
 * and a {@code <service>_app} role that the service uses.
 *
 * <p>One container per service and JVM, started on first use. In a test class:
 *
 * <pre>{@code
 * @DynamicPropertySource
 * static void database(DynamicPropertyRegistry registry) {
 *     ServicePostgres.forService("booking").register(registry);
 * }
 * }</pre>
 */
public final class ServicePostgres {

    /** Test-only passwords for a throwaway container. */
    public static final String MIGRATOR_PASSWORD = "test-migrator";

    public static final String APP_PASSWORD = "test-app";

    private static final Pattern IMAGE = Pattern.compile("image:\\s*(postgres:\\S+)");

    private static ServicePostgres instance;

    private final String service;
    private final PostgreSQLContainer container;

    private ServicePostgres(String service) {
        this.service = service;
        Path root = repositoryRoot();
        String upper = service.toUpperCase(Locale.ROOT);
        this.container = new PostgreSQLContainer(postgresImage(root))
                .withEnv("SERVICES", service)
                .withEnv(upper + "_DB_MIGRATOR_PASSWORD", MIGRATOR_PASSWORD)
                .withEnv(upper + "_DB_APP_PASSWORD", APP_PASSWORD)
                .withCopyFileToContainer(
                        MountableFile.forHostPath(
                                root.resolve("deploy/local/postgres/init/01-service-databases.sh"), 0755),
                        "/docker-entrypoint-initdb.d/01-service-databases.sh");
        container.start();
    }

    /** The container for this service, started once per JVM. */
    public static synchronized ServicePostgres forService(String service) {
        if (instance == null) {
            instance = new ServicePostgres(service);
        } else if (!instance.service.equals(service)) {
            throw new IllegalStateException("One service per test JVM: " + instance.service + " is already running");
        }
        return instance;
    }

    /** Points the application at the container: the service runs as the app role, Flyway as the migrator role. */
    public void register(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", this::jdbcUrl);
        registry.add("spring.datasource.username", () -> service + "_app");
        registry.add("spring.datasource.password", () -> APP_PASSWORD);
        registry.add("spring.flyway.user", () -> service + "_migrator");
        registry.add("spring.flyway.password", () -> MIGRATOR_PASSWORD);
    }

    public String jdbcUrl() {
        return "jdbc:postgresql://%s:%d/%s".formatted(container.getHost(), container.getMappedPort(5432), service);
    }

    private static String postgresImage(Path root) {
        Path compose = root.resolve("deploy/local/docker-compose.yml");
        try {
            Matcher matcher = IMAGE.matcher(Files.readString(compose));
            if (!matcher.find()) {
                throw new IllegalStateException("No postgres image in " + compose);
            }
            return matcher.group(1);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static Path repositoryRoot() {
        Path dir = Path.of("").toAbsolutePath();
        while (dir != null && !Files.exists(dir.resolve("mise.toml"))) {
            dir = dir.getParent();
        }
        if (dir == null) {
            throw new IllegalStateException("Tests must run inside the FeastRound repository");
        }
        return dir;
    }
}

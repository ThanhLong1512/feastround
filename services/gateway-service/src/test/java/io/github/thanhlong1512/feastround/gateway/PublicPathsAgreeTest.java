package io.github.thanhlong1512.feastround.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

/**
 * A path that a service serves without a token is useless if the gateway refuses it first. Every entry of
 * {@code feastround.security.public-paths} in a service must therefore be in the gateway's list too, written the
 * same way. The gateway may list fewer paths than it routes, never fewer than the services open.
 */
class PublicPathsAgreeTest {

    private static final Path SERVICES = Path.of("..");

    @Test
    void everyPathAServiceOpensIsOpenAtTheGateway() throws IOException {
        List<String> gateway = publicPaths(SERVICES.resolve("gateway-service"));
        Map<String, List<String>> services = new TreeMap<>();
        try (Stream<Path> modules = Files.list(SERVICES)) {
            modules.filter(module -> module.getFileName().toString().endsWith("-service"))
                    .filter(module -> !module.getFileName().toString().equals("gateway-service"))
                    .forEach(module -> services.put(module.getFileName().toString(), publicPaths(module)));
        }

        assertThat(services).as("the services were found").containsKeys("booking-service", "payment-service");
        services.forEach((service, paths) -> assertThat(gateway)
                .as("public paths of " + service + " at the gateway")
                .containsAll(paths));
    }

    private static List<String> publicPaths(Path module) {
        Path file = module.resolve("src/main/resources/application.yaml");
        try (Reader reader = Files.newBufferedReader(file)) {
            Object value = dig(new Yaml().load(reader), "feastround", "security", "public-paths");
            return switch (value) {
                case null -> List.of();
                case String one -> Stream.of(one.split(",")).map(String::strip).toList();
                case List<?> many ->
                    many.stream().map(String::valueOf).map(String::strip).toList();
                default -> throw new IllegalStateException("Unexpected public-paths in " + file + ": " + value);
            };
        } catch (IOException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static Object dig(Object node, String... keys) {
        for (String key : keys) {
            if (!(node instanceof Map<?, ?> map)) {
                return null;
            }
            node = map.get(key);
        }
        return node;
    }
}

package io.github.thanhlong1512.feastround.platform.security;

import java.util.List;
import java.util.Set;
import org.springframework.http.HttpMethod;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;

/** The requests that need no token: the probes and metrics, and the paths a service declares public. */
final class PublicPaths {

    private static final Set<String> METHODS = Set.of("GET", "HEAD", "POST", "PUT", "PATCH", "DELETE", "OPTIONS");
    private static final PathPatternRequestMatcher.Builder PATHS = PathPatternRequestMatcher.withDefaults();

    private PublicPaths() {}

    /** Health probes, build info and Prometheus metrics; not reachable from outside through the gateway. */
    static RequestMatcher operations() {
        return new OrRequestMatcher(
                PATHS.matcher(HttpMethod.GET, "/actuator/health"),
                PATHS.matcher(HttpMethod.GET, "/actuator/health/**"),
                PATHS.matcher(HttpMethod.GET, "/actuator/info"),
                PATHS.matcher(HttpMethod.GET, "/actuator/prometheus"));
    }

    /** The paths of {@code feastround.security.public-paths}; fails at start-up on an entry it cannot read. */
    static List<RequestMatcher> declared(List<String> entries) {
        return entries.stream().map(PublicPaths::matcher).toList();
    }

    static RequestMatcher matcher(String entry) {
        String[] parts = entry.strip().split("\\s+");
        if (parts.length == 1 && parts[0].startsWith("/")) {
            return PATHS.matcher(parts[0]);
        }
        if (parts.length == 2 && METHODS.contains(parts[0]) && parts[1].startsWith("/")) {
            return PATHS.matcher(HttpMethod.valueOf(parts[0]), parts[1]);
        }
        throw new IllegalArgumentException(
                "feastround.security.public-paths: expected \"/path/**\" or \"GET /path/**\", got \"" + entry + "\"");
    }
}

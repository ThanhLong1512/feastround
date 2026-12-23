package io.github.thanhlong1512.feastround.gateway;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Drops the headers that only FeastRound itself may set, before anything else sees the request. Services will trust
 * who the caller is and which tenant it acts for only from a verified token, never from a header, but removing these
 * at the edge means a client cannot slip one past a service that gets this wrong.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
class UntrustedHeaderFilter extends OncePerRequestFilter {

    /** Lower-case prefixes of the headers a client may not send. */
    static final List<String> PREFIXES = List.of("x-tenant-", "x-user-");

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        chain.doFilter(new WithoutUntrustedHeaders(request), response);
    }

    static boolean isUntrusted(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        return PREFIXES.stream().anyMatch(lower::startsWith);
    }

    private static final class WithoutUntrustedHeaders extends HttpServletRequestWrapper {

        WithoutUntrustedHeaders(HttpServletRequest request) {
            super(request);
        }

        @Override
        public String getHeader(String name) {
            return isUntrusted(name) ? null : super.getHeader(name);
        }

        @Override
        public Enumeration<String> getHeaders(String name) {
            return isUntrusted(name) ? Collections.emptyEnumeration() : super.getHeaders(name);
        }

        @Override
        public Enumeration<String> getHeaderNames() {
            List<String> names = Collections.list(super.getHeaderNames()).stream()
                    .filter(name -> !isUntrusted(name))
                    .toList();
            return Collections.enumeration(names);
        }
    }
}

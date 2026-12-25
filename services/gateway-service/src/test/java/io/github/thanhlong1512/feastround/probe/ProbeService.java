package io.github.thanhlong1512.feastround.probe;

import io.github.thanhlong1512.feastround.platform.tenant.TenantContext;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.core.Ordered;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * A stand-in for a FeastRound service behind the gateway: it runs platform-starter exactly like booking-service
 * does, and tells what it saw. It counts every request that reaches it, before any check, so a test can tell
 * whether the gateway stopped a request or passed it on.
 */
@SpringBootApplication
@RestController
public class ProbeService {

    public static final AtomicInteger RECEIVED = new AtomicInteger();

    /** What the service knows about the caller. */
    @GetMapping("/api/v1/floor/me")
    Map<String, Object> me(Authentication caller) {
        Map<String, Object> me = new LinkedHashMap<>();
        me.put("tenantId", TenantContext.tenantId().map(UUID::toString).orElse("none"));
        me.put("restaurantId", TenantContext.restaurantId().map(UUID::toString).orElse("none"));
        me.put(
                "roles",
                caller.getAuthorities().stream()
                        .map(GrantedAuthority::getAuthority)
                        .filter(authority -> authority.startsWith("ROLE_"))
                        .sorted()
                        .toList());
        return me;
    }

    @GetMapping("/api/v1/floor/reports")
    @PreAuthorize("hasRole('MANAGER')")
    String reports() {
        return "reports of " + TenantContext.requireTenant();
    }

    @GetMapping("/api/v1/payments/vnpay/ipn")
    String ipn() {
        return "ipn received";
    }

    @Bean
    FilterRegistrationBean<OncePerRequestFilter> countEveryRequest() {
        FilterRegistrationBean<OncePerRequestFilter> registration =
                new FilterRegistrationBean<>(new OncePerRequestFilter() {
                    @Override
                    protected void doFilterInternal(
                            HttpServletRequest request, HttpServletResponse response, FilterChain chain)
                            throws ServletException, IOException {
                        RECEIVED.incrementAndGet();
                        chain.doFilter(request, response);
                    }
                });
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE);
        return registration;
    }
}

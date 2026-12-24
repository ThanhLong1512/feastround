package io.github.thanhlong1512.feastround.platform.testapp;

import io.github.thanhlong1512.feastround.platform.tenant.TenantContext;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class SecuredController {

    /** What the service knows about the caller. */
    @GetMapping("/me")
    Map<String, Object> me(Authentication caller) {
        Map<String, Object> me = new LinkedHashMap<>();
        me.put("tenantId", TenantContext.tenantId().map(UUID::toString).orElse("none"));
        me.put("restaurantId", TenantContext.restaurantId().map(UUID::toString).orElse("none"));
        me.put(
                "authorities",
                caller.getAuthorities().stream()
                        .map(GrantedAuthority::getAuthority)
                        .sorted()
                        .toList());
        return me;
    }

    @GetMapping("/reports")
    @PreAuthorize("hasRole('MANAGER')")
    String reports() {
        return "reports of " + TenantContext.requireTenant();
    }

    @GetMapping("/counter")
    String counter() {
        return "counter of " + TenantContext.requireRestaurant();
    }

    @GetMapping("/public/hello")
    String hello() {
        return "hello";
    }

    @GetMapping("/menu")
    String menu() {
        return "menu";
    }

    @PostMapping("/menu")
    String changeMenu() {
        return "changed";
    }
}

package io.github.thanhlong1512.feastround.platform.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.GrantedAuthority;

class RealmRoleConverterTest {

    @Test
    void keepsTheFeastRoundRolesAndDropsTheOthers() {
        Map<String, Object> claims = Map.of(
                "realm_access",
                Map.of(
                        "roles",
                        List.of("default-roles-feastround", "offline_access", "diner", "platform-admin", "diner")));

        assertThat(authorities(claims)).containsExactly("ROLE_DINER", "ROLE_PLATFORM_ADMIN");
    }

    @Test
    void mapsEveryRoleOfTheRealm() {
        Map<String, Object> claims =
                Map.of("realm_access", Map.of("roles", List.of("diner", "host", "manager", "platform-admin")));

        assertThat(authorities(claims))
                .containsExactly("ROLE_DINER", "ROLE_HOST", "ROLE_MANAGER", "ROLE_PLATFORM_ADMIN");
    }

    @Test
    void namesAreMatchedExactly() {
        assertThat(authorities(Map.of("realm_access", Map.of("roles", List.of("MANAGER", "Manager", " manager")))))
                .isEmpty();
    }

    @Test
    void aMissingOrMisshapenClaimGivesNoAuthority() {
        assertThat(authorities(Map.of())).isEmpty();
        assertThat(authorities(Map.of("realm_access", "manager"))).isEmpty();
        assertThat(authorities(Map.of("realm_access", Map.of("roles", "manager"))))
                .isEmpty();
        assertThat(authorities(Map.of("realm_access", Map.of("roles", List.of(1, Map.of())))))
                .isEmpty();
    }

    private static List<String> authorities(Map<String, Object> claims) {
        return RealmRoleConverter.authorities(claims).stream()
                .map(GrantedAuthority::getAuthority)
                .toList();
    }
}

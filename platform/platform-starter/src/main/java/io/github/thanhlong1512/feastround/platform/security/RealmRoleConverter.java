package io.github.thanhlong1512.feastround.platform.security;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * Reads the {@code realm_access.roles} claim that Keycloak puts in access tokens and keeps the roles listed in
 * {@link FeastRoundRole}. A claim that is missing or has an unexpected shape gives no authority, never an error.
 */
final class RealmRoleConverter implements Converter<Jwt, Collection<GrantedAuthority>> {

    static final String REALM_ACCESS = "realm_access";

    @Override
    public Collection<GrantedAuthority> convert(Jwt jwt) {
        return authorities(jwt.getClaims());
    }

    static List<GrantedAuthority> authorities(Map<String, Object> claims) {
        if (!(claims.get(REALM_ACCESS) instanceof Map<?, ?> realmAccess)
                || !(realmAccess.get("roles") instanceof Collection<?> roles)) {
            return List.of();
        }
        return roles.stream()
                .map(FeastRoundRole::fromRealmRole)
                .flatMap(Optional::stream)
                .distinct()
                .<GrantedAuthority>map(role -> new SimpleGrantedAuthority(role.authority()))
                .toList();
    }
}

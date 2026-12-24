package io.github.thanhlong1512.feastround.platform.security;

import java.util.Optional;

/**
 * The realm roles of Keycloak that mean something to FeastRound, and the Spring authority each becomes. Use them as
 * {@code @PreAuthorize("hasRole('MANAGER')")}. Other realm roles ({@code offline_access}, the default composite, …)
 * give no authority.
 */
public enum FeastRoundRole {
    DINER("diner"),
    HOST("host"),
    MANAGER("manager"),
    PLATFORM_ADMIN("platform-admin");

    private final String realmRole;

    FeastRoundRole(String realmRole) {
        this.realmRole = realmRole;
    }

    /** The name of the role in the Keycloak realm, for example {@code platform-admin}. */
    public String realmRole() {
        return realmRole;
    }

    /** The Spring authority, for example {@code ROLE_PLATFORM_ADMIN}. */
    public String authority() {
        return "ROLE_" + name();
    }

    static Optional<FeastRoundRole> fromRealmRole(Object value) {
        for (FeastRoundRole role : values()) {
            if (role.realmRole.equals(value)) {
                return Optional.of(role);
            }
        }
        return Optional.empty();
    }
}

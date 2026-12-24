package io.github.thanhlong1512.feastround.platform.security;

import io.github.thanhlong1512.feastround.platform.tenant.Tenancy;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * Reads the tenant from the {@code tenant_id} and {@code restaurant_id} claims. Keycloak writes them as lower-case
 * UUID strings (the realm enforces the format); anything else means the token was not made by our realm as
 * configured, so the token is rejected as a whole.
 */
final class TenantClaims {

    static final String TENANT_ID = "tenant_id";
    static final String RESTAURANT_ID = "restaurant_id";

    private static final Pattern LOWER_CASE_UUID =
            Pattern.compile("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");

    private TenantClaims() {}

    /**
     * The tenancy the claims describe.
     *
     * @throws InvalidTenantClaimsException when a claim is not a lower-case UUID string, or a restaurant comes without
     *     a tenant
     */
    static Tenancy from(Map<String, Object> claims) {
        UUID tenant = uuid(claims, TENANT_ID);
        UUID restaurant = uuid(claims, RESTAURANT_ID);
        if (restaurant != null && tenant == null) {
            throw new InvalidTenantClaimsException(RESTAURANT_ID + " without " + TENANT_ID);
        }
        return tenant == null ? Tenancy.NONE : new Tenancy(tenant, restaurant);
    }

    private static @Nullable UUID uuid(Map<String, Object> claims, String name) {
        Object value = claims.get(name);
        if (value == null) {
            return null;
        }
        if (value instanceof String text && LOWER_CASE_UUID.matcher(text).matches()) {
            return UUID.fromString(text);
        }
        throw new InvalidTenantClaimsException(name + " is not a lower-case UUID");
    }

    /** Rejects, while the token is decoded, a token whose tenant claims {@link #from} would refuse. */
    static OAuth2TokenValidator<Jwt> validator() {
        return jwt -> {
            try {
                from(jwt.getClaims());
                return OAuth2TokenValidatorResult.success();
            } catch (InvalidTenantClaimsException ex) {
                return OAuth2TokenValidatorResult.failure(
                        new OAuth2Error(OAuth2ErrorCodes.INVALID_TOKEN, "Invalid tenant claims", null));
            }
        };
    }

    static final class InvalidTenantClaimsException extends RuntimeException {

        InvalidTenantClaimsException(String message) {
            super(message);
        }
    }
}

package io.github.thanhlong1512.feastround.platform.tenant;

import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * Whom the caller works for. A diner and a platform administrator belong to no tenant; a manager belongs to a tenant
 * (an owner or a chain); a host also belongs to one restaurant (branch) of that tenant.
 *
 * @param tenantId the tenant, or {@code null}
 * @param restaurantId the restaurant, or {@code null}; never set without a tenant
 */
public record Tenancy(@Nullable UUID tenantId, @Nullable UUID restaurantId) {

    /** The caller belongs to no tenant. */
    public static final Tenancy NONE = new Tenancy(null, null);

    public Tenancy {
        if (restaurantId != null && tenantId == null) {
            throw new IllegalArgumentException("A restaurant always belongs to a tenant");
        }
    }
}

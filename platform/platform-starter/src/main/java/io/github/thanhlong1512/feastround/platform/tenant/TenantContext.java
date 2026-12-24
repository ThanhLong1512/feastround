package io.github.thanhlong1512.feastround.platform.tenant;

import io.github.thanhlong1512.feastround.platform.error.AuthErrors;
import io.github.thanhlong1512.feastround.platform.error.FeastRoundException;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * The tenant of the request being handled. In a service it is set from the {@code tenant_id} and
 * {@code restaurant_id} claims of the verified access token, and from nothing else: never from a header, a path
 * variable or the body. Code that needs the tenant asks here:
 *
 * <pre>{@code
 * UUID tenant = TenantContext.requireTenant(); // 403 when the caller belongs to no tenant
 * }</pre>
 *
 * <p>The value is a {@link ScopedValue}: it exists only while the request is handled, on the thread that handles it,
 * and cannot leak into the next request that reuses a thread. Work handed to another thread (an executor, an
 * asynchronous controller) does not see it; pass the ids along explicitly.
 */
public final class TenantContext {

    private static final ScopedValue<Tenancy> CURRENT = ScopedValue.newInstance();

    private TenantContext() {}

    /** The tenancy of the caller; {@link Tenancy#NONE} outside a request or for a caller with no tenant. */
    public static Tenancy current() {
        return CURRENT.orElse(Tenancy.NONE);
    }

    public static Optional<UUID> tenantId() {
        return Optional.ofNullable(current().tenantId());
    }

    public static Optional<UUID> restaurantId() {
        return Optional.ofNullable(current().restaurantId());
    }

    /** The tenant of the caller; a caller with none gets 403 {@code FR-AUTH-002}. */
    public static UUID requireTenant() {
        return tenantId()
                .orElseThrow(() -> new FeastRoundException(
                        AuthErrors.AUTH_FORBIDDEN, "This action is only for the staff of a restaurant."));
    }

    /** The restaurant of the caller; a caller with none (a manager, a diner) gets 403 {@code FR-AUTH-002}. */
    public static UUID requireRestaurant() {
        return restaurantId()
                .orElseThrow(() -> new FeastRoundException(
                        AuthErrors.AUTH_FORBIDDEN, "This action is only for the staff of one restaurant."));
    }

    /**
     * Runs {@code operation} with {@code tenancy} as the current tenancy. The security filter of the starter calls
     * it for every request. Anything else may call it only with a tenancy that comes from a verified source, such as
     * a test or an event from another service.
     */
    public static <R, X extends Throwable> R callAs(Tenancy tenancy, ScopedValue.CallableOp<? extends R, X> operation)
            throws X {
        return ScopedValue.where(CURRENT, Objects.requireNonNull(tenancy, "tenancy"))
                .call(operation);
    }
}

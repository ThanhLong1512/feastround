# platform-starter

What every FeastRound service gets by adding this dependency. Nothing has to be configured.

## Errors: RFC 9457 problem details

Every error response is `application/problem+json` with two extra members:

| Member | Meaning |
|---|---|
| `code` | A stable FeastRound error code, `FR-<AREA>-<NNN>`. Clients act on this, never on the text. |
| `traceId` | The trace of the request, when tracing is active. Quote it when reporting a problem. |

Validation errors also have `errors`: a list of `{field, message}`.

- Common codes are in `CommonErrors` (`FR-COMMON-001` validation, `003` not found, `099` internal error, …).
- A service defines its own codes as `ErrorCode` constants and throws `FeastRoundException`:

  ```java
  static final ErrorCode TABLE_TAKEN = new ErrorCode("FR-BOOKING-001", HttpStatus.CONFLICT, "Table already taken");

  throw new FeastRoundException(TABLE_TAKEN, "Table 4 is taken at 19:00.");
  ```

- Unexpected errors are logged with the stack trace and answered with a generic 500. Nothing internal reaches the client.
- A service that needs different handling declares its own `ResponseEntityExceptionHandler` bean, and the starter steps aside.

## Security: a gateway token on every call

A service that depends on `spring-boot-starter-security-oauth2-resource-server` gets these rules without configuration:

| Rule | How |
|---|---|
| Every request needs an access token from the `feastround` realm | Signature (keys from the realm's JWKS), expiry, issuer |
| The token must be meant for FeastRound | Its `aud` contains `gateway`; ID tokens and tokens for other clients are refused |
| Open without a token | `GET /actuator/health/**`, `/actuator/info`, `/actuator/prometheus`, and `feastround.security.public-paths` |
| Roles | `realm_access.roles` → `ROLE_DINER`, `ROLE_HOST`, `ROLE_MANAGER`, `ROLE_PLATFORM_ADMIN` (`FeastRoundRole`) |
| No session, no cookies | Stateless, so CSRF protection is off |

Errors are problem details like any other: **401** `FR-AUTH-001` (no token, or a bad one) and **403** `FR-AUTH-002` (the role or tenant does not allow it). The detail never says which check failed. When Keycloak does not hand out its keys in time, the token cannot be checked at all: **503** `FR-AUTH-003` with `Retry-After: 10`, never a 500 or a request that hangs.

```java
@PreAuthorize("hasRole('MANAGER')")
@GetMapping("/api/v1/restaurants/{id}/reports")
Report reports(@PathVariable UUID id) { … }
```

Public paths are listed per service, optionally with one method:

```yaml
feastround:
  security:
    public-paths:
      - /api/v1/payments/vnpay/ipn        # any method
      - GET /api/v1/restaurants/**        # reading only
```

Where tokens come from, by default the local Keycloak (`KEYCLOAK_PORT`, 8180). A cluster overrides them:

| Property | Default |
|---|---|
| `spring.security.oauth2.resourceserver.jwt.issuer-uri` | `http://localhost:8180/realms/feastround` |
| `spring.security.oauth2.resourceserver.jwt.jwk-set-uri` | the issuer + `/protocol/openid-connect/certs` |
| `spring.security.oauth2.resourceserver.jwt.audiences` | `gateway` |

The keys are fetched when the first token arrives, so a service starts while Keycloak is down. Fetching them may take at most `feastround.security.jwks.connect-timeout` and `read-timeout` (2 seconds each).

Browsers may call from other origins only when they are listed, and never with cookies (the token travels in a header). Only the gateway lists one:

```yaml
feastround:
  security:
    cors:
      allowed-origins: ${WEB_BASE_URL:http://localhost:3000}
```

Tests sign their own tokens with `TestRealm` from platform-test, which also publishes the keys, so the real decoder runs: `TestRealm.shared().register(registry)` in a `@DynamicPropertySource`, then `"Bearer " + TestRealm.shared().sign(TestRealm.manager())`. A service with its own `SecurityFilterChain` bean replaces the rules above (the token checks stay).

## Tenant: from the token, never from the request

`TenantContext` holds the tenant of the request, read from the `tenant_id` and `restaurant_id` claims of the verified token. A header, a path variable or a field in the body can never change it.

| Caller | `tenantId()` | `restaurantId()` |
|---|---|---|
| Diner, platform admin | empty | empty |
| Manager | the tenant | empty |
| Host | the tenant | the restaurant (branch) |

```java
UUID tenant = TenantContext.requireTenant();         // 403 FR-AUTH-002 when the caller has none
UUID restaurant = TenantContext.requireRestaurant(); // 403 for a manager or a diner
```

- A claim that is not a lower-case UUID, or a restaurant without a tenant, makes the whole token invalid (401).
- The value is a Java `ScopedValue`: it lives only while the request is handled, on that thread. Work handed to an executor does not see it; pass the ids along.
- Row-level security in PostgreSQL reads it ([ADR-0004](../../docs/adr/0004-shared-schema-multi-tenancy-with-forced-rls.md)). In a service with a database, the starter's transaction manager runs `select set_config('app.tenant_id', ?, true)` as the first statement of every transaction: the caller's tenant, or the empty string when there is none. The value ends with the transaction, so it cannot reach the next request on the same pooled connection.
- Services never set it themselves. A statement outside a transaction, or a transaction without a tenant, sees only rows a policy allows to everyone (such as published restaurants) and can write nothing that belongs to a tenant.
- Work without a request (a consumer, a scheduled job) sets the tenant from a verified source with `TenantContext.callAs(new Tenancy(tenant, null), () -> ...)` and opens its transaction inside.
- `ServiceBaselineTests` fails a service whose transactions do not start with the setting, for example after replacing the transaction manager.

## Logs: JSON, one object per line

Console logs use the Elastic Common Schema (ECS), with `service.name` from `spring.application.name` and the trace id from the MDC. For plain text while debugging locally, set `LOGGING_STRUCTURED_FORMAT_CONSOLE=` (empty).

**Never log personal data:** names, phone numbers, email addresses, payment details, tokens or full request bodies. Log ids instead (reservation id, restaurant id). The detail of a `FeastRoundException` is sent to the client, so the same rule applies to it.

## Operations: health, info and metrics

A service with `spring-boot-starter-actuator` gets, without any configuration:

| Endpoint | What it gives |
|---|---|
| `/actuator/health/liveness`, `/actuator/health/readiness` | The probes Kubernetes uses |
| `/actuator/info` | `build.version` and `git.commit.id`: which code the running process is |
| `/actuator/prometheus` | Every metric, tagged with `application=<spring.application.name>` |

The version and the commit come from the build: `platform/service-parent` runs `build-info` and `git-commit-id-maven-plugin`. A service can override any default in its `application.yaml`.

## JSON

- Dates, times and durations are ISO-8601 strings: `"2027-01-15T12:30:00Z"`, `"19:00:00"`, `"PT1H30M"`.
- Unknown properties are ignored, so adding a field is never a breaking change. Input is checked by Bean Validation and the OpenAPI contract.

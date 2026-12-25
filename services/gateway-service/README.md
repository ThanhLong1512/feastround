# gateway-service

The single entry point of the API. Each path goes to the service that owns the resource, unchanged. The gateway has
no database and no business logic.

| Path | Service | Default address |
|---|---|---|
| `/api/v1/bookings/**` | booking | `BOOKING_URL`, `http://localhost:8081` |
| `/api/v1/restaurants/**`, `/api/v1/branches/**`, `/api/v1/menus/**` | restaurant | `RESTAURANT_URL`, `http://localhost:8082` |
| `/api/v1/deposits/**`, `/api/v1/payments/**` | payment | `PAYMENT_URL`, `http://localhost:8083` |
| `/api/v1/floor/**` | floor | `FLOOR_URL`, `http://localhost:8084` |

Routes are declared in [application.yaml](src/main/resources/application.yaml) with Spring Cloud Gateway Server
MVC, on virtual threads.
It calls the services with Apache HttpClient 5, up to 200 connections per service. Not the JDK client: on a reused
connection it sometimes failed inside the JDK and the client got a 500 (#65).

## What the gateway does to a request

- **Drops `X-Tenant-*` and `X-User-*` headers** from the client before anything else runs. Who the caller is and
  which tenant it acts for come only from a verified token, never from a header a client could set.
- **Checks the token** with the same rules as every service (platform-starter): Keycloak signature, expiry, issuer,
  audience `gateway`, well-formed tenant claims. A request without a valid token gets 401 here and never reaches a
  service. The services check it again: the gateway is the first wall, not the only one.
- **Lets through without a token** only the paths in `feastround.security.public-paths`, today the VNPay payment
  notification. Every path a service opens must be opened here too; `PublicPathsAgreeTest` fails otherwise.
- **Allows browsers from one origin only**, `WEB_BASE_URL` (`http://localhost:3000` locally), without cookies.
- Passes `Authorization` and every other header on unchanged. Roles and tenants are the services' decision: a diner
  calling a manager API gets 403 from the service, not from the gateway.

## Errors

When the service behind a path cannot answer, the client gets problem details with a FeastRound code:

| Status | Code | When |
|---|---|---|
| 503 | `FR-GATEWAY-001` | the service is not running or cannot be reached within 2 seconds |
| 504 | `FR-GATEWAY-002` | the service did not answer within 10 seconds; the request may have been carried out |
| 502 | `FR-GATEWAY-003` | the exchange broke, for example the connection was reset |
| 404 | `FR-COMMON-003` | no route for the path |
| 401 | `FR-AUTH-001` | no token, or one that is invalid, expired or meant for another client |
| 503 | `FR-AUTH-003` | Keycloak did not hand out its keys within 2 seconds; retry after 10 seconds |

The service URL appears in the log, never in the response.

## Run and test

```
make run SERVICE=booking     # and any other service
make run SERVICE=gateway     # http://localhost:8080/actuator/health
```

`GatewayServiceIntegrationTest` puts the gateway in front of four small fake services built on the JDK HTTP server,
with tokens signed by `TestRealm` (platform-test). It checks each route, that method, query, body and token pass
unchanged, that the untrusted headers never arrive, that bad tokens stop at the gateway, the VNPay path, CORS, that
20 concurrent requests reach one service together, and the timeout.

`GatewayKeycloakIntegrationTest` runs the real chain: Keycloak and keycloak-config-cli in containers load the realm
from `deploy/keycloak/realm/`, demo users sign in, and the gateway passes their tokens to a small service running
platform-starter. A diner gets 403 from a manager API, a manager gets in and the service sees the tenant of the
token, an ID token is refused. It takes about a minute and about 1 GB of memory; the image tags come from
`deploy/local/docker-compose.yml`. It extends `OperationsBaselineTests` from `platform-test`: the probes, the version and commit, and the
metrics, without the database checks of `ServiceBaselineTests`.

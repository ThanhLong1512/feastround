# booking-service

Reservations and table allocation. It is also the **template for every other service**: copy its structure, not its code.

## Structure

```
io.github.thanhlong1512.feastround.booking
├── domain                     business rules in plain Java
├── application                use cases and the ports they need
└── adapter
    ├── in.web                 HTTP controllers
    └── out.persistence        PostgreSQL through JDBC
```

`ArchitectureTest` applies the shared rules from `platform-test` (`HexagonalArchitecture`): the domain uses no framework, the application never calls an adapter directly, inbound adapters never reach outbound ones, and packages have no cycles.

## Database roles

| Role | Used by | Can |
|---|---|---|
| `booking_migrator` | Flyway, at start-up | own the `booking` schema, change tables |
| `booking_app` | the service | read and write rows only; no DDL, no `BYPASSRLS`, no other database |

The roles come from `deploy/local/postgres/init`. Tests use the same script through `ServicePostgres`, so tests and local development cannot drift apart.

## Tests every service shares

`BookingServiceIntegrationTest` extends `ServiceBaselineTests` from `platform-test`. The service starts against that database and must prove that:
- Flyway ran as `booking_migrator`;
- the service runs as `booking_app`, which owns nothing, has no `BYPASSRLS` and cannot change the schema;
- the liveness and readiness probes are up;
- `/actuator/info` shows the version and the git commit;
- `/actuator/prometheus` tags every metric with `application`.

## Run it

```
make up                     # PostgreSQL and the rest of the local infrastructure
make run SERVICE=booking    # http://localhost:8081/actuator/health
```

## A new service from this template

1. Copy the module and rename the package, the artifact and `spring.application.name`. Pick the next free port (see the table in the root README).
2. Keep `platform/service-parent` as the parent. It brings the web stack, actuator, Prometheus, the platform starter, the test support and the build that records the version and the commit. The service's own `pom.xml` lists only what is its own, such as the database driver.
3. Add the module to the root `pom.xml`.
4. Add the service to `SERVICES` and its two passwords in `.env.example`, and pass them to Postgres in `deploy/local/docker-compose.yml`. Then run `make env` and `make clean up`: the databases are created only on an empty volume.
5. Keep `ArchitectureTest` and the integration test that extends `ServiceBaselineTests`; they must pass before any feature code.

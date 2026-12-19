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

## Run it

```
make up                     # PostgreSQL and the rest of the local infrastructure
make run SERVICE=booking    # http://localhost:8081/actuator/health
```

## A new service from this template

1. Copy the module and rename the package, the artifact and `spring.application.name`. Pick the next free port.
2. Add the module to the root `pom.xml`.
3. Add the service to `SERVICES` and its two passwords in `.env.example`, and pass them to Postgres in `deploy/local/docker-compose.yml`.
4. Keep `ArchitectureTest` and the integration test; they must pass before any feature code.

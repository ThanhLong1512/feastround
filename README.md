# FeastRound

A platform for restaurants and pubs in Vietnam: table reservations with deposits first, then ordering, payments and floor management. Many restaurants share one platform, each with its own isolated data.

> **Status:** under construction. The services start and pass their baseline checks, but have no features yet.

## Services

| Service | Port | Owns |
|---|---|---|
| [gateway](services/gateway-service) | 8080 | The single entry point: sends each API path to the service that owns it |
| [booking](services/booking-service) | 8081 | Reservations and table allocation |
| [restaurant](services/restaurant-service) | 8082 | Restaurants, branches, areas, tables, time bands, deposit rules, menus |
| [payment](services/payment-service) | 8083 | Deposits and refunds through each restaurant's own VNPay merchant |
| [floor](services/floor-service) | 8084 | The room during service: tables occupied and free |
| [notification](services/notification-service) | 8085 | E-mails and other messages, sent once per event |

Each service behind the gateway has its own database and two roles: one that runs migrations and one that the service uses, without `BYPASSRLS`. Every service exposes `/actuator/health`, `/actuator/info` (version and commit) and `/actuator/prometheus`.

```
make up                       # PostgreSQL, Kafka, Valkey, Mailpit
make run SERVICE=restaurant   # one service, against make up
make run SERVICE=gateway      # http://localhost:8080/api/v1/... reaches the services that run
make help                     # every command
```

## Planned stack

Java 25 and Spring Boot 4 microservices, PostgreSQL, Kafka, Keycloak, Next.js, Kubernetes with Argo CD, OpenTelemetry.

## How the work is done

Every change goes through an issue, a branch and a pull request, even though this is a solo project. See [CONTRIBUTING.md](CONTRIBUTING.md) and the [working agreement](docs/process/working-agreement.md).

## Security

Report vulnerabilities privately as described in [SECURITY.md](SECURITY.md).

## License

Copyright (c) 2026 Thanh Long. All rights reserved. The code is public to read, not to reuse. See [LICENSE](LICENSE).

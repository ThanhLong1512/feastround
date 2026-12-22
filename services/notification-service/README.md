# notification-service

E-mails and other messages to diners and staff, sent exactly once per event.

Built from the [booking-service](../booking-service/README.md) template: the same hexagonal packages, the same
architecture rules and the same baseline tests. There is no feature code yet.

| | |
|---|---|
| Port | `8085` |
| Database and schema | `notification` |
| Roles | `notification_migrator` runs Flyway and owns the schema; `notification_app` is the running service, rows only |

```
make up
make run SERVICE=notification    # http://localhost:8085/actuator/health
```

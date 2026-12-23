# floor-service

The room during service: the host marks tables occupied and free, and is warned before an overstay blocks the next booking.

Built from the [booking-service](../booking-service/README.md) template: the same hexagonal packages, the same
architecture rules and the same baseline tests. There is no feature code yet.

| | |
|---|---|
| Port | `8084` |
| Database and schema | `floor` |
| Roles | `floor_migrator` runs Flyway and owns the schema; `floor_app` is the running service, rows only |

```
make up
make run SERVICE=floor    # http://localhost:8084/actuator/health
```

# restaurant-service

Restaurants and their branches, areas, tables, time bands, deposit rules and menus.

Built from the [booking-service](../booking-service/README.md) template: the same hexagonal packages, the same
architecture rules and the same baseline tests. There is no feature code yet.

| | |
|---|---|
| Port | `8082` |
| Database and schema | `restaurant` |
| Roles | `restaurant_migrator` runs Flyway and owns the schema; `restaurant_app` is the running service, rows only |

```
make up
make run SERVICE=restaurant    # http://localhost:8082/actuator/health
```

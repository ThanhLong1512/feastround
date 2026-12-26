# restaurant-service

Restaurants and their branches, areas, tables, time bands, deposit rules and menus.

Built from the [booking-service](../booking-service/README.md) template: the same hexagonal packages, the same
architecture rules and the same baseline tests.

The first contract-first service: its HTTP API is [api/openapi/restaurant.yaml](../../api/openapi/restaurant.yaml), and
the build generates the controller interface and the API models from it (see [api/README.md](../../api/README.md)).

## Endpoints

| | Access | |
|---|---|---|
| `GET /api/v1/restaurants/{restaurantId}` | public | the profile of a published restaurant: address, cuisines, price per person, opening hours, seating areas and amenities; a draft or unknown id gives 404 |

## Data and tenants

`restaurant`, `opening_period` and `area` belong to a tenant and use forced row-level security, as
[ADR-0004](../../docs/adr/0004-shared-schema-multi-tenancy-with-forced-rls.md) describes. Each table has two policies:

- `tenant_isolation`: with `app.tenant_id` set, a transaction sees and writes only that tenant's rows;
- `public_read`: anyone may read a published restaurant and its opening hours and areas, which is what the public
  page needs. Writing always needs the tenant.

| | |
|---|---|
| Port | `8082` |
| Database and schema | `restaurant` |
| Roles | `restaurant_migrator` runs Flyway and owns the schema; `restaurant_app` is the running service, rows only |

```
make up
make run SERVICE=restaurant    # http://localhost:8082/actuator/health
```

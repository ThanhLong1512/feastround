# payment-service

Deposits and refunds through each restaurant's own VNPay merchant; the platform never holds the money.

Built from the [booking-service](../booking-service/README.md) template: the same hexagonal packages, the same
architecture rules and the same baseline tests. There is no feature code yet.

| | |
|---|---|
| Port | `8083` |
| Database and schema | `payment` |
| Roles | `payment_migrator` runs Flyway and owns the schema; `payment_app` is the running service, rows only |

```
make up
make run SERVICE=payment    # http://localhost:8083/actuator/health
```

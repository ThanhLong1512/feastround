# ADR-0004: Shared-schema multi-tenancy with forced row-level security

- Status: accepted
- Date: 2026-12-26
- Related: #41, [ADR-0002](0002-exclusion-constraint-over-distributed-locks.md), [ADR-0003](0003-orchestrated-saga-for-deposits.md)

## Context and problem

FeastRound serves many restaurant owners on one platform. A **tenant** is an owner or a chain: a manager sees every branch of the tenant, and a host works at one branch. Diners belong to no tenant, and can book at any restaurant.

The worst bug this product can have, after a double booking, is one owner seeing another owner's guests: names, phone numbers, party sizes, deposits. One missing `WHERE tenant_id = ?` in one query is enough to cause it, and code review does not reliably catch a line that is absent.

Some of this is already in place:

- **Each service has two database roles** (the local init script, since #25). `<svc>_migrator` owns the schema and runs Flyway. `<svc>_app` runs the service: rows only, no DDL, no `BYPASSRLS`.
- **The tenant comes from the token only** (`TenantContext`, since #30). It is read from the `tenant_id` and `restaurant_id` claims of a verified token, never from a header, a path or a body.

What remains is how the database itself keeps tenants apart, and how that is proven.

Constraints:
- one developer;
- one 12 GB node shared by five services, Kafka and Keycloak;
- tenants that are small restaurants, many of them, each with little data;
- no cost.

## Decision drivers

- **A forgotten filter must not leak data.** The database must refuse, not just the application.
- **Fail closed.** A request with no tenant sees nothing, rather than everything.
- **One migration, one schema, one connection pool per service**, whatever the number of tenants.
- **The rule must be checked by tests that can fail**, including a test that finds a new table without protection.
- **Diners must still see their own bookings** across restaurants.

## Options considered

1. **Shared schema, filter in the application only.** Every query adds `WHERE tenant_id = ?`.
   - Pros: simplest; no database features to learn.
   - Cons: one forgotten filter, one hand-written report query or one new repository method leaks every tenant. Nothing in the database notices.
2. **Shared schema with row-level security (RLS).** Every tenant-owned table has a `tenant_id` column and a policy. The service sets the tenant for each transaction, and PostgreSQL adds the filter to every statement.
   - Pros:
     - **A forgotten filter returns no rows instead of other tenants' rows,** and an insert for another tenant is rejected.
     - One schema, one Flyway run, one pool.
     - Cheap for thousands of small tenants.
   - Cons:
     - **Easy to switch off by accident.** A table owner and any role with `BYPASSRLS` skip the policies.
     - **Every statement must run inside a transaction that has the tenant set.**
     - **Policies affect query plans,** so every column a policy uses needs an index.
3. **Schema per tenant.** Each tenant gets its own schema; the connection's `search_path` selects it.
   - Pros: strong separation; one tenant's data can be exported or deleted by dropping its schema.
   - Cons:
     - **Every migration runs once per tenant.** A failure halfway leaves tenants on different versions.
     - **The catalog grows with the number of tenants,** and pooled connections must reset `search_path` safely.
     - **Reports across tenants** (for the platform admin) need dynamic SQL.
4. **Database per tenant.**
   - Pros: the strongest separation; noisy tenants can be moved.
   - Cons:
     - **One pool per tenant** on a 12 GB node is not possible for more than a handful of tenants.
     - **Provisioning becomes part of signing up a restaurant.**
     - Built for large customers with compliance needs, which these tenants are not.

## Decision

We chose **option 2: one shared schema per service, a `tenant_id` column on every tenant-owned table, and forced row-level security**, on top of the filter the application writes anyway. The application filter keeps queries clear and fast; RLS is the safety net that makes a forgotten filter harmless.

### The rules

1. **Roles.** Flyway runs as `<svc>_migrator`, the owner. The service runs as `<svc>_app`, which owns nothing and has no `BYPASSRLS`. Nothing in the application connects as the owner or as a superuser.
2. **Every tenant-owned table** has `tenant_id uuid NOT NULL`, then `ENABLE` and **`FORCE ROW LEVEL SECURITY`**. `FORCE` applies the policies to the owner too, so a data migration run by `<svc>_migrator` cannot read or change other tenants by mistake. Superusers still bypass RLS, which is why no service uses one.
3. **The policy:**

   ```sql
   CREATE POLICY tenant_isolation ON booking
     USING      (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
     WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);
   ```

   - `USING` filters reads, updates and deletes; `WITH CHECK` rejects writing a row for another tenant.
   - `NULLIF(…, '')` is required. Once a connection has set `app.tenant_id` in a transaction, the value reads back as the empty string, not as null, after the transaction ends. Without `NULLIF`, the next statement on that pooled connection would fail with "invalid input syntax for type uuid". With it, the value is null, the comparison is never true, and the statement sees no rows.
4. **The tenant is set per transaction, never per session.** The service runs `SELECT set_config('app.tenant_id', ?, true)` as the first statement of each transaction, with the value from `TenantContext`. `true` makes it local to the transaction, so the value disappears at commit or rollback and cannot leak into the next request that borrows the connection. `set_config` is used instead of `SET LOCAL` because it accepts a bind parameter. The platform starter does this in one place, `DataSourceTransactionManager.prepareTransactionalConnection`. Services do not write it themselves.
5. **No tenant, no rows.** A statement outside a transaction, or in a request without a tenant, sees nothing and can write nothing. That is the behaviour we want: the bug shows up at once as empty results in a test, not as a leak in production.
6. **Diners** have no tenant. A table that diners read across tenants gets a second, read-only policy on the owner of the row, for example `diner_id = NULLIF(current_setting('app.user_id', true), '')::uuid`, with `app.user_id` set from the token's subject in the same way. Policies of the same kind combine with `OR`.
7. **Every column used in a policy is indexed** (`tenant_id`, and `diner_id` where a diner policy exists). With both indexes, PostgreSQL combines them; with one missing, a query on the table falls back to reading the whole table.
8. **Branch scope stays in the application.** A host may act only on their own branch: `TenantContext.requireRestaurant()` and a `restaurant_id` condition in the query. RLS guards the tenant boundary, which is where a leak would cross owners; a host seeing another branch of the same owner is a permission bug, tested as such, but not a breach between companies.
9. **Public data has no tenant policy.** Restaurant profiles, menus and opening hours are meant to be read by anyone, and live in tables without `tenant_id`, or with a policy that allows reading published rows only.
10. **Work without a request** (Kafka consumers, scheduled jobs) sets the tenant from a verified source, such as the event that names it, through `TenantContext.callAs`. A job that really spans tenants processes them one by one, each in its own transaction with its own tenant.

### Constraints still see every row

Unique and exclusion constraints are checked against all rows, whatever the policies. That is what ADR-0002 needs: no double booking, even across tenants. When the conflicting row belongs to a tenant the caller cannot see, PostgreSQL reports the conflict without printing that row's values ("Key conflicts with existing key."), so no data leaks through the error.

### What was checked on PostgreSQL 18.7

| Check | Result |
|---|---|
| `<svc>_app`, no tenant set | 0 rows |
| `<svc>_app`, tenant A set in a transaction | only A's rows |
| Insert a row for tenant B while A is set | rejected: "new row violates row-level security policy" |
| `app.tenant_id` after the transaction ends | `''` on the same connection; casting it without `NULLIF` fails |
| Owner (`<svc>_migrator`) without / with `FORCE` | sees all rows / sees 0 rows |
| `<svc>_app` runs `ALTER TABLE … DISABLE ROW LEVEL SECURITY` | rejected: "must be owner of table" |
| Booking a table already taken by another tenant's row | `23P01`, with the other row's values hidden |
| Diner with `app.user_id` set, no tenant | only their own bookings |
| Plan with the tenant and diner indexes | `BitmapOr` of both indexes; without the diner index, a sequential scan |
| Catalog query for tables with `tenant_id` but RLS not enabled and forced | finds both a table with no RLS and one with RLS enabled but not forced |

## Consequences

- **Positive:**
  - A forgotten filter returns no rows instead of another tenant's data.
  - One schema and one migration per service, whatever the number of tenants.
  - The rule is visible in the migrations and checked by tests.
- **Negative / accepted trade-offs:**
  - Every statement that touches tenant data must run in a transaction; read-only endpoints need `@Transactional(readOnly = true)`.
  - Every policy column needs an index.
  - One tenant cannot be moved or restored alone as easily as with a schema or database each; an export is a filtered query.
  - Tenants share the node, so one heavy tenant can slow the others. Rate limits (S5) and query timeouts are the answer at this scale.
- **Follow-ups:**
  - S7-04: the starter sets `app.tenant_id` and `app.user_id` per transaction, and the baseline tests below.
  - The booking and allocation tables (#42, S8) are the first to follow these rules.
  - S18: the same tenant check for WebSocket subscriptions.

## Validation

Three kinds of tests, all of which can fail:

1. **The catalog guard**, in the shared service baseline tests: after Flyway runs, a query lists every table in the service's schema that has a `tenant_id` column without both `relrowsecurity` and `relforcerowsecurity`. The list must be empty. A new table that forgets RLS fails the build of its service, before any data exists.
2. **The database test** for every tenant-owned table, as `<svc>_app` in Testcontainers:
   - with tenant A set, B's rows are invisible and cannot be updated or deleted;
   - writing a row for tenant B is rejected;
   - without a tenant, the table looks empty.
3. **The cross-tenant API test** for every endpoint, with real tokens for two tenants from the Keycloak realm:
   - **REST:**
     - tenant A's manager reads, changes and deletes tenant B's resources by id, and gets `404` every time, never `403`, so the response does not reveal that the id exists;
     - lists return only A's rows;
     - a host of branch 1 gets the same answer for branch 2 of the same tenant.
   - **WebSocket (S18):**
     - the tenant is checked when a client subscribes, not only when it connects;
     - a client of tenant A that subscribes to a topic of tenant B gets an error frame;
     - an event published for tenant B is never delivered to it.

As a control, each database test runs once more with the policy dropped, and must then see tenant B's rows. If it does not, the test data is wrong, and the test fails.

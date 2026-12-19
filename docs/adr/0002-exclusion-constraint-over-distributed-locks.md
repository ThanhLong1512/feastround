# ADR-0002: Exclusion constraint over distributed locks

- Status: accepted
- Date: 2026-12-19
- Related: #32

## Context and problem

The promise FeastRound makes to a restaurant is simple: **a table is never given to two parties at the same time.** If it breaks once, on a Saturday night with a full room, the restaurant stops trusting the product.

Many paths try to take the same table at the same moment:

- diners booking online, often many at once when a busy evening opens;
- the host entering a booking taken by phone or chat;
- the host seating a walk-in with one tap;
- a party that stays longer than planned and runs into the next booking.

The business rules make the problem harder than one slot per table:

- **Time is a range, not a slot.** How long a party keeps a table depends on the restaurant's time band (for example 90 minutes at lunch, 2.5 hours in the evening, 3 hours on Friday and Saturday nights). Two bookings conflict when their ranges overlap, even if they start at different times.
- **Tables can be combined.** A party of twelve can take tables 4, 5 and 6 together, from the combinations the restaurant declares. The party either gets every table or none of them.
- **Holds expire.** A booking holds its tables until the diner confirms by email or pays the deposit, and frees them when that time runs out.
- **Walk-ins use the same tables.** The number of free tables must be exact, because the deposit rule depends on it: when few tables are left in a time band, a deposit is required.

The question is where the guarantee lives, and how it is proven.

## Decision drivers

- Correct under any concurrency, on every write path, including ones written later.
- Correct for overlapping ranges and for several tables in one booking, not only for equal slots.
- No new moving part on the hot path. PostgreSQL is already there; the budget is zero.
- A failure must be cheap to detect and turn into a clear answer for the user: "this time was just taken, here are others".
- The claim "zero double bookings" must be testable, in CI, by a test that can fail.

## Options considered

1. **Check, then insert, in the application.** Query for an overlapping booking and insert if there is none.
   - Pros: simple to write.
   - Cons: a race by design. Two transactions both see no conflict and both insert. Measured on PostgreSQL 18.7 with 90 concurrent inserts of overlapping ranges for one table: **3, 3 and 2 bookings** succeeded in three runs. This is the bug the decision exists to prevent, and the control case of the test below.
2. **Distributed lock in Valkey (Redlock or a single-node lock)** on a key such as `table:<id>`, held while checking and inserting.
   - Pros: familiar pattern; keeps contention away from the database.
   - Cons:
     - **The lock and the transaction are separate.** A lease can expire during a long GC pause or a slow commit, and a second writer then gets in. Making that safe needs fencing tokens, which the database has to check, so the database ends up enforcing correctness anyway.
     - **Ranges do not map to keys.** A lock per time slot misses overlaps between bands. A lock per table makes every booking on that table wait for each other, and a combined booking has to take several locks in a fixed order.
     - **Every path must use it.** A script, a migration or a future service that writes without the lock breaks the promise silently.
     - **Valkey becomes critical.** Locally it is a single node with no failover, and a lost lock means a lost guarantee.
3. **`SELECT … FOR UPDATE` on the table rows**, then check and insert.
   - Pros: correct when every path follows it; uses only PostgreSQL.
   - Cons:
     - **Correctness lives in code, not in the schema.** Forgetting the lock in one path reintroduces the race, and no test of the other paths would notice.
     - **Ordering matters.** Combined tables must be locked in a fixed order to avoid deadlocks.
     - **It serializes all bookings of a table**, even ones that do not overlap.
4. **`SERIALIZABLE` isolation** for the booking transaction.
   - Pros: PostgreSQL detects the read-write conflict and aborts one transaction with `40001`.
   - Cons:
     - **Only as strong as the weakest transaction.** The guarantee holds only if every transaction that touches the data runs as `SERIALIZABLE`; one path at the default `READ COMMITTED` is not protected.
     - **More aborts.** Predicate locks can abort transactions that did not really conflict, and every caller needs a retry loop.
     - **The schema says nothing.** Reading it does not reveal the rule.
5. **Exclusion constraint in PostgreSQL** on `table_allocation`:

   ```sql
   CREATE EXTENSION IF NOT EXISTS btree_gist;

   ALTER TABLE table_allocation
     ADD CONSTRAINT no_double_booking
     EXCLUDE USING gist (table_id WITH =, during WITH &&)
     WHERE (status IN ('HELD', 'CONFIRMED', 'SEATED'));
   ```

   - Pros:
     - **Enforced by the database on every write, whatever the path,** with the same index that answers "is this table free".
     - **Overlaps of any shape are caught.** `during` is a half-open `tstzrange`, so 11:00–13:00 and 13:00–15:00 do not conflict.
     - **Combined bookings are all or nothing,** because all their rows are inserted in one transaction.
     - **Failures have their own error.** A conflict raises SQLSTATE `23P01`, which maps directly to a 409 response.
   - Cons:
     - **Tied to PostgreSQL.**
     - **The constraint cannot read the clock,** so an expired hold blocks its table until something marks it expired.
     - **Partitioning is limited** (see below).
     - **Writes to the same table queue briefly** on the index while one of them commits.

## Decision

We chose **option 5, an exclusion constraint**. The guarantee lives in the schema, so it holds for every path, present and future, and the database proves it on each write. The other options either race (1), move the guarantee to a place that can fail separately from the data (2), or depend on every developer remembering a rule (3, 4).

What was checked on PostgreSQL 18.7, the version in `deploy/local`:

- `booking_migrator` can create `btree_gist`: it owns the database, and `btree_gist` is a trusted extension.
- An overlapping insert fails with `23P01`, naming the conflicting range.
- Back-to-back ranges are accepted, and rows outside the active statuses do not block.
- A combined booking that conflicts on one table leaves no row for any of its tables.
- 90 concurrent inserts of overlapping ranges for one table: exactly 1 succeeded and 89 failed with `23P01`.

### How the business rules use it

| Rule | How it is enforced |
|---|---|
| Duration by time band | The application computes `during` from the restaurant's time band and day, plus the time to clear and reset the tables, which grows with the party size (tiers the restaurant configures). The constraint only sees the range. |
| Combined tables | One row per table, all in one transaction. A conflict on any table rolls back all of them. |
| Hold expiry | `HELD` rows carry `expires_at`. A job marks expired holds `EXPIRED` every minute. When an insert fails with `23P01`, the service first expires any conflicting `HELD` rows past `expires_at` in the same transaction, then retries, at most 3 times, so a table is never blocked by a hold that has already run out. |
| Walk-in seated by the host | A `SEATED` row from now until the end of the time band, through the same constraint. A walk-in can never take a table that is booked for later in that range. |
| Party leaves ("đã về") | The upper bound of `during` is set to now, which frees the rest of the range at once. |
| Party stays longer | Extending `during` is an update through the same constraint. If the next booking starts, the update fails with `23P01`, and the host is warned 15 minutes before the next party is due. |
| Walk-in share by weekday, deposit when few tables are left | These are policies for search and pricing, not for correctness. They read the real number of free tables, which the constraint keeps exact. |

The constraint does not depend on the tenant: table ids are UUIDs, unique across all restaurants. Row-level security on `tenant_id` decides who can see the rows (a separate ADR).

### Partitioning and archiving

`table_allocation` is **not partitioned by month**. PostgreSQL 17 and later accept an exclusion constraint on a partitioned table only when every partition key column is compared with `=` in the constraint. Checked on 18.7:

- `PARTITION BY RANGE (starts_at)` is rejected: "EXCLUDE constraint … lacks column starts_at which is part of the partition key".
- `PARTITION BY HASH (table_id)` is accepted, since `table_id WITH =` is an equality.

A constraint on each monthly partition instead would let a booking that crosses midnight at the end of a month escape the check against the next partition. That breaks the promise.

The table stays small instead. A scheduled job moves allocations that ended more than 90 days ago into `table_allocation_archive`, which has no constraint and can be partitioned by month for reports. Even at 100 restaurants with 30 tables and 4 parties a table each day, that leaves about one million live rows, which a GiST index handles without trouble. The `reservation` table carries no such constraint and can be partitioned later if reports need it. If `table_allocation` ever needs partitioning, it will be `HASH (table_id)`.

## Consequences

- **Positive:**
  - One guarantee, in one place, visible in the schema.
  - No extra infrastructure.
  - A conflict becomes a 409 with other free times, instead of a silent double booking.
- **Negative / accepted trade-offs:**
  - Booking correctness depends on PostgreSQL features (`btree_gist`, `tstzrange`), and moving to another database would mean redesigning it.
  - An expired hold can block its table for up to a minute in the worst case, for paths that do not retry; the retry in the booking path removes that delay where it matters.
  - The archive job becomes part of operations.
  - Concurrent writes on one table wait for each other briefly. That is the intended behaviour.
- **Follow-ups:**
  - S8 booking: the migration, the retry on `23P01`, `Idempotency-Key`, and the concurrency test below.
  - The archive job, when the table first grows.
  - The ADR on row-level security for `tenant_id`.

## Validation

The claim "zero double bookings" is proven by a test that runs in CI on every change to the booking service and **can fail**:

1. **The test:** 200 virtual threads book the same table and the same time band through the application service, against a real PostgreSQL in Testcontainers, released together by a latch.
2. **The assertions:** exactly 1 booking succeeds, and 199 get the conflict error (409, with a `FR-BOOKING-*` code). An invariant query then counts overlapping active rows for the same table, and must return 0.
3. **The variants:**
   - ranges that overlap without being equal;
   - combined bookings that share one table (4+5 against 5+6);
   - a walk-in against an online booking;
   - a party that stays longer than planned;
   - a hold that has expired and must be reclaimed.
4. **The control:** the same test against the check-then-insert path (option 1) must report more than one success. If it does not, the test is not concurrent enough to prove anything, and it fails.

The pool size and timings of this test are recorded in its pull request.

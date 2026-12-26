# Design: reservations, table allocation and deposits

- Status: accepted, implemented in S8–S11
- Date: 2026-12-26
- Related: #42, [ADR-0002](../adr/0002-exclusion-constraint-over-distributed-locks.md) (no double booking), [ADR-0003](../adr/0003-orchestrated-saga-for-deposits.md) (deposit saga), [ADR-0004](../adr/0004-shared-schema-multi-tenancy-with-forced-rls.md) (tenants)

This document is what S8–S11 build. The ADRs record why; this records what, in enough detail to write the migrations, the endpoints and the tests. Where an ADR already says it, this document links to it instead of repeating it.

## 1. Words

| Term | Meaning |
|---|---|
| Tenant | An owner or a chain of restaurants. Managers see all its branches. |
| Restaurant | One branch, with its own floor, hours and rules. Hosts work at one. |
| Area | A part of the floor the diner can choose: inside, outside, air-conditioned room, private room. |
| Table | A physical table with a seat range, for example 2–4. |
| Combination | A set of tables the restaurant has declared can be joined, with its own seat range, for example tables 4+5+6 for 10–14. |
| Time band | A period of a day of the week with a default sitting time, for example Friday 17:00–23:00, 3 hours. |
| Reservation | One party's booking: who, how many, when, where, its state and its deposit. |
| Allocation | One table given to one reservation for one time range. A reservation on a combination has one allocation per table. |
| Walk-in | A party with no booking, seated by the host with one tap. |

## 2. Defaults a restaurant can change

These are the values FeastRound starts with. A restaurant's manager can change each of them, and a change applies only to bookings made afterwards (§4, invariant I6).

| Setting | Default | Decided |
|---|---|---|
| Sitting time | By time band, for example lunch 90 minutes, evening 2.5 hours, Friday and Saturday evening 3 hours | 2026-12-19 |
| Time to clear and reset a table, added after each party | By party size: 1–4 people 10 minutes, 5–10 people 15 minutes, more than 10 or a combination 25 minutes | 2026-12-19 |
| Share of tables kept for walk-ins, not bookable online | Monday–Thursday 20 %, Friday–Sunday 10 % | 2026-12-19, 2026-12-26 |
| Deposit for large parties | 50,000 đ per person, from 8 people | 2026-12-26 |
| Deposit when tables are scarce | Required when 20 % or fewer of the restaurant's tables are free in the time band, at the same 50,000 đ per person | 2026-12-19, 2026-12-26 |
| Other deposit rules | Peak hours, private rooms, special dates: off until the restaurant turns them on | 2026-12-19 |
| How far ahead a diner can book | 30 days | 2026-12-26 |
| Latest booking before arrival | 30 minutes | 2026-12-26 |
| Time to confirm by e-mail, or to pay the deposit | 15 minutes, fixed | 2026-12-19, 2026-12-23 |
| Free cancellation until | 1 hour before arrival | 2026-12-23 |
| No-show after | 15 minutes past the start without check-in | 2026-12-23 |
| Warning to the host before an overstay blocks the next party | 15 minutes | 2026-12-19 |

## 3. Domain model

restaurant-service owns the configuration: restaurants, areas, tables, combinations, time bands and rules. booking-service keeps a read-only copy of what it needs, updated from `RestaurantConfigurationChanged` events through the outbox (#38), so a booking never waits on another service.

```mermaid
erDiagram
    RESTAURANT ||--o{ AREA : has
    AREA ||--o{ DINING_TABLE : has
    RESTAURANT ||--o{ TABLE_COMBINATION : declares
    TABLE_COMBINATION }o--o{ DINING_TABLE : joins
    RESTAURANT ||--o{ TIME_BAND : opens
    RESTAURANT ||--o{ RESERVATION : receives
    RESERVATION ||--|{ TABLE_ALLOCATION : holds
    DINING_TABLE ||--o{ TABLE_ALLOCATION : "is given in"
    RESERVATION ||--o| SAGA_INSTANCE : "runs (with a deposit)"
```

booking-service's tables. Every one carries `tenant_id` and follows ADR-0004; ids are UUIDv7, so they sort by creation time.

- **`reservation`**
  - `id`, `tenant_id`, `restaurant_id`, `area_id`.
  - `party_size`, `starts_at` (`timestamptz`).
  - `source`: `ONLINE`, `HOST` (phone or chat) or `WALK_IN`.
  - `state` (§5) and `version`, for optimistic locking.
  - The diner: `diner_id` (the token subject, or null for a guest without an account), `guest_name`, `guest_email`, `guest_phone`, `locale` (`vi` or `en`).
  - The snapshot (invariant I6): `deposit_amount` (whole đồng, `bigint`, null when none), `deposit_reason` (`LARGE_PARTY`, `SCARCITY`, `PEAK`, `PRIVATE_ROOM` or `SPECIAL_DATE`), `cancel_cutoff`, `sitting_minutes`, `turnover_minutes`.
  - `manage_token_hash`: SHA-256 of the link a guest uses to see or cancel the booking (§8).
  - `confirm_deadline`, `created_at`, `updated_at`.
- **`table_allocation`**
  - `id`, `tenant_id`, `reservation_id`, `table_id`.
  - `during` (`tstzrange`, half-open): from `starts_at` to the end of the sitting plus the turnover time.
  - `status`: `HELD`, `CONFIRMED`, `SEATED`, `RELEASED` or `EXPIRED`.
  - `expires_at`, for `HELD` only.
  - The exclusion constraint of ADR-0002 on `(table_id WITH =, during WITH &&)` for `HELD`, `CONFIRMED` and `SEATED`.
- **`saga_instance`** (ADR-0003): only for reservations with a deposit.
- **`idempotency_record`** (§7).
- **The copied configuration**: `restaurant_config`, `area`, `dining_table`, `table_combination`, `time_band`, each with the version of the event that wrote it.

## 4. Invariants

Each one names what enforces it. A rule with no enforcer is a wish, so every row has one.

| # | Invariant | Enforced by |
|---|---|---|
| I1 | A table is never held by two active allocations whose times overlap. | Exclusion constraint (ADR-0002) |
| I2 | A reservation's tables are all in its restaurant and its area, and their seats cover the party: one table whose range contains the party size, or one declared combination. | Allocator (§6), and a check in the domain before insert |
| I3 | All allocations of a reservation are written in one transaction: all or none. | One transaction per command |
| I4 | A reservation's allocations follow its state: `HELD` while waiting for e-mail or deposit, `CONFIRMED` once confirmed, `SEATED` after check-in, `RELEASED` or `EXPIRED` once it no longer needs the table. | State transitions in the domain; property test (§11) |
| I5 | A reservation with a deposit is `CONFIRMED` only if a payment for it succeeded. | Saga (ADR-0003) |
| I6 | Deposit, cut-off, sitting and turnover times are copied into the reservation when the tables are held. A later rule change never changes an existing reservation. | Snapshot columns, never recomputed |
| I7 | Tenant A never reads or writes tenant B's rows. | RLS (ADR-0004) |
| I8 | Times are compared only in the database's clock (`now()`), stored in UTC, and shown in the restaurant's time zone (`Asia/Ho_Chi_Minh`, no daylight saving). | Column types, and no `Instant.now()` in a decision |
| I9 | The walk-in share limits online bookings only. A host can always seat a walk-in or enter a phone booking on any free table. | Allocator (§6) |
| I10 | `starts_at` is at least 30 minutes and at most 30 days ahead (the restaurant's settings) for `ONLINE`. Hosts may enter any time, including now. | Validation in the application |

## 5. Lifecycle of a reservation

There are three ways in, and they meet in `CONFIRMED`:

- **Online, no deposit.** The diner confirms by e-mail within 15 minutes. A diner signed in with Google or a verified e-mail skips this, because Keycloak has already verified the address (`email_verified` claim).
- **Online, with deposit.** Paying confirms it; there is no e-mail step. This is the saga of ADR-0003, and its states are the same.
- **Host.** A phone or chat booking is `CONFIRMED` at once. A walk-in is `SEATED` at once.

```mermaid
stateDiagram-v2
    [*] --> AWAITING_EMAIL: online, no deposit, e-mail not verified
    [*] --> AWAITING_DEPOSIT: online, deposit required
    [*] --> CONFIRMED: host booking, or diner with verified e-mail
    [*] --> SEATED: walk-in
    AWAITING_EMAIL --> CONFIRMED: link clicked within 15 minutes
    AWAITING_EMAIL --> EXPIRED: 15 minutes passed
    AWAITING_EMAIL --> CANCELLED: diner cancels
    AWAITING_DEPOSIT --> CONFIRMED: deposit paid (ADR-0003)
    AWAITING_DEPOSIT --> EXPIRED: not paid (ADR-0003)
    CONFIRMED --> SEATED: host checks in
    CONFIRMED --> CANCELLED: diner or restaurant cancels
    CONFIRMED --> NO_SHOW: 15 minutes late, not checked in
    NO_SHOW --> SEATED: host checks in late
    SEATED --> COMPLETED: host taps "left"
```

- **What the allocations do:**
  - `HELD` in `AWAITING_EMAIL` and `AWAITING_DEPOSIT`, with `expires_at` = `confirm_deadline`;
  - `CONFIRMED` in `CONFIRMED`;
  - `SEATED` in `SEATED`;
  - `RELEASED` when the reservation is cancelled or completed, or becomes a no-show;
  - `EXPIRED` when it expires.
- **When a no-show arrives late:** the tables were released, so checking in holds them again through the constraint. If another party has the table by then, the host picks a free one.
- **When the party leaves early:** "left" also sets the upper bound of `during` to now, so the table is free for the rest of the evening at once.
- **Money states** (`REFUND_PENDING`, `REFUNDED`, `REFUND_FAILED`, `FORFEITED`) exist only for reservations with a deposit. They follow ADR-0003 and are left out of the diagram. A cancellation with a deposit goes to `REFUND_PENDING` or `FORFEITED`, depending on the cut-off copied into the reservation. In ADR-0003, check-in (`SEATED` here) ends the saga as `COMPLETED`: from then on, no money is at stake.

**Overstay.** A seated party that stays past the end of `during` blocks nothing until the next allocation of the table starts. 15 minutes before that start, the host screen warns which party has to move or which table the next party gets instead. Extending a sitting is an update of `during` through the same constraint: it fails with `23P01` if the next party is due, and the host picks another table.

## 6. Allocation

The diner picks a time, a party size and an area. The system picks the tables. Hosts can move a party to another table, and choosing a table on the floor plan comes in S18.

**1. The range.**
`during = [starts_at, starts_at + sitting + turnover)`. The sitting time comes from the time band that contains `starts_at` on that day of the week; the turnover time comes from the party size, using the tiers in §2. A start whose sitting runs past the end of the band keeps the band's sitting time; the restaurant's closing time is the limit.

**2. The candidates, in order of preference.**
1. Single tables in the area whose seat range contains the party size, the fewest empty seats first. Ties go to the table the restaurant ranked first, then to the lowest id, so the choice is deterministic.
2. Declared combinations in the area whose seat range contains the party size, the fewest empty seats first, then the fewest tables.

**3. The walk-in share (I9).**
For an `ONLINE` booking, the allocator first counts the tables of the restaurant that are free for the whole range. If taking the candidate would leave fewer free tables than the walk-in share of the restaurant's tables (rounded up) for that day, the candidate is skipped. Host bookings and walk-ins ignore this rule.

**4. The deposit.**
A deposit is required when any rule applies:
- the party is 8 people or more;
- the count from step 3 is 20 % or fewer of the restaurant's tables, counted before this booking;
- a peak, private-room or special-date rule the restaurant turned on applies.

The amount is 50,000 đ times the party size. Only one deposit is charged, whatever the number of rules that apply, and the first one that matched is recorded as the reason.

**5. The insert.**
- Insert the reservation and the candidate's allocations in one transaction (I3).
- **On `23P01`:**
  - the allocator first expires conflicting `HELD` rows whose `expires_at` has passed, and tries the same candidate once more (ADR-0002);
  - otherwise it moves to the next candidate, up to 5 candidates or 3 conflicts, whichever comes first.
- **When nothing fits:** 409 `FR-BOOKING-001` with up to 6 alternatives, in this order:
  - the same area within 30 and 60 minutes earlier or later;
  - then other areas at the same time.

**Search versus the truth.** The availability endpoint reads without locks and may be a moment out of date. The insert is the only answer that counts, which is why a 409 always comes with alternatives instead of an error page.

## 7. Idempotency-Key

Clients retry: a phone loses its connection, a button is tapped twice. A retry must never create a second reservation or a second cancellation.

| Rule | Value |
|---|---|
| Required on | `POST /api/v1/bookings` and every command on a booking (confirmation, cancellation, check-in, departure, and so on). Without it: 400 `FR-COMMON-001`. |
| Format | A UUID the client generates for one user action, and reuses only when retrying that action. |
| Scope | The pair (caller, key). The caller is the token's subject, or the guest session for a diner without an account (§8). The same key from two callers is two different keys. |
| Stored | The scope, the key, a SHA-256 hash of the method, the path and the canonical JSON body, the state (`IN_FLIGHT` or `DONE`), the response status and body, and the time of creation. |
| Retention | 24 hours. A scheduled job deletes older records. A retry after that is a new request. |
| Same key, same request, finished | The stored response is returned, with the header `Idempotent-Replayed: true`. No code runs again. |
| Same key, different request | 422 `FR-COMMON-007` "Idempotency key reused with a different request". |
| Same key while the first is still running | 409 `FR-COMMON-008` with `Retry-After: 1`. |

**How it is stored.**
1. **The claim.** The first request inserts the record as `IN_FLIGHT`, in a transaction of its own. A unique key on (scope, key) makes exactly one request win.
2. **The command.** The command runs in its own transaction, and the same transaction marks the record `DONE` with the response. So either the booking and the stored response both exist, or neither does.
3. **A crash in between.** An `IN_FLIGHT` record older than 30 seconds is treated as abandoned: the next retry takes it over and runs the command, which is safe because nothing was committed.
4. **Which answers are stored.** Validation errors and conflicts are final answers, so they are stored and replayed. Errors with status 500 and above are not: the record is deleted, and a retry runs again.

## 8. Diners without an account

Booking without an account is allowed (decided 2026-12-19).

- **How the guest reaches the API.** The web BFF (#34) calls the API with its own client token. It also passes a random guest-session id, kept in an HttpOnly cookie. booking-service accepts that id only when the token belongs to the BFF client, and uses it as the caller for idempotency (§7).
- **The e-mail.** The confirmation e-mail carries a manage link with a random 256-bit token. Only its SHA-256 hash is stored (`manage_token_hash`). The link shows the booking and allows confirming and cancelling it, and nothing else. It stops working 24 hours after the reservation ends.
- **The e-mail address is the only identity.** Signing in later with the same verified e-mail attaches past bookings to the account, as a one-time step the diner confirms.

## 9. Money flow

```mermaid
flowchart LR
    D[Diner] -- pays deposit --> V[VNPay]
    V -- settles to --> M["Restaurant's own merchant account"]
    V -- IPN, signed --> P[payment-service]
    P -- DepositPaid --> B[booking-service]
    P -- "refund, with the restaurant's credentials" --> V
    V -- returns money --> D
```

- **FeastRound never holds funds.** Each restaurant has its own VNPay merchant account, and the diner pays the restaurant directly. Collecting money on behalf of others needs a licence from the State Bank of Vietnam, which FeastRound does not have and does not want. A refund is a call to VNPay for that restaurant's merchant account (ADR-0003).
- **Amounts** are whole đồng in `bigint`. The VNPay amount (×100) exists only inside the VNPay adapter.
- **payment-service keeps a ledger** of every payment, refund and their results, for reconciliation with VNPay's reports. Money that has moved is never edited: corrections are new ledger lines.
- **No fee in the MVP.** FeastRound takes nothing from deposits. Any future fee is invoiced separately, never deducted from a deposit, so the licensing position above does not change.
- **Who keeps a forfeited deposit or a no-show's deposit:** the restaurant, since it already has the money. Whether it is deducted from the bill is the cashier's decision, outside FeastRound.

## 10. Failure modes

| # | What happens | How it is handled | Proven by |
|---|---|---|---|
| F1 | The diner taps "book" twice, or the phone retries | Same Idempotency-Key: one reservation, and the second call gets the stored response (§7) | Integration test with concurrent duplicates |
| F2 | Two diners, or a diner and a host on the phone, want the same table at the same moment | Constraint: one wins; the other gets the next candidate or 409 with alternatives | The 200-thread test (ADR-0002) |
| F3 | A hold expired, but the expiry job has not run yet | The allocator expires it on conflict and retries (ADR-0002) | Integration test |
| F4 | The confirmation e-mail never arrives, or the diner never clicks | The outbox retries delivery. The deadline stays 15 minutes; then `EXPIRED`, tables released, and the diner can book again | Saga-scanner test with the e-mail sink |
| F5 | The same IPN arrives several times, a payment comes late, or a pod crashes mid-saga | ADR-0003: idempotent consumers, the late-payment step L, deadlines stored as rows | ADR-0003 validation |
| F6 | Kafka is down | Commands still commit with their outbox rows. Messages go out when Kafka is back. Deadlines are checked in PostgreSQL, so expiry still works | Chaos test, S10 |
| F7 | The restaurant changes its rules or deposits while bookings exist | Snapshots (I6): existing reservations keep their terms | Unit test |
| F8 | The restaurant deletes a table or a combination with future allocations | Refused, listing the affected reservations, until the host moves them | restaurant-service test, and an event consumer test in booking |
| F9 | A party stays longer than planned | Warning 15 minutes before the next party. Extending the sitting goes through the constraint (§5) | Integration test |
| F10 | The host seats a walk-in at the wrong table | Moving a party is one update of `table_id` per allocation through the same constraint | Integration test |
| F11 | Configuration events arrive late or out of order | Each copied row keeps the version of the event that wrote it; older versions are ignored. Until a restaurant's first event arrives, it accepts no online bookings | Consumer test with reordered events |
| F12 | A server clock is wrong | Decisions use the database's `now()` only (I8) | Code review and an ArchUnit rule against `Instant.now()` in `domain` |
| F13 | A request carries another tenant's id | RLS returns nothing; the API answers 404 (ADR-0004) | Cross-tenant tests |
| F14 | Someone guesses a manage link | 256-bit random token, only its hash stored, and a rate limit at the gateway (S5) | Unit test, and a security review |

## 11. Tests that define "done"

- **The 200-thread allocation test** (ADR-0002), with its variants: overlapping ranges, combinations, walk-in against online, and its control.
- **A property test of the state machine** above together with ADR-0003's: after any sequence of events, I4 and I5 hold, and no reservation in a final state holds a table.
- **The idempotency tests:** 50 concurrent identical requests give one reservation and 49 identical responses; a different body with the same key gives 422; a crash simulated between claim and command, then a retry, gives one reservation.
- **The cross-tenant tests** of ADR-0004 for every endpoint.

## 12. Measurements to collect

Collected as Micrometer metrics from S8, on the Grafana dashboard of booking-service from S10.

| Metric | Why |
|---|---|
| Hold latency, p50 and p95, by outcome (held, conflict, nothing fits) | The cost of the constraint and of retries under load |
| `23P01` conflicts per hold, and holds that needed a second candidate | How contended tables really are; whether 5 candidates is enough |
| Bookings answered with alternatives, and how many alternatives were then booked | Whether the 409 path still turns into a booking |
| Seats left empty per allocated table (party size against seat range) | Whether the allocator wastes big tables on small parties |
| E-mail confirmations within 15 minutes, and the time to confirm | Whether 15 minutes is enough, and how much spam the step stops |
| Expired holds, by reason (no e-mail click, not paid) | Lost bookings worth a reminder |
| Deposits by reason (large party, scarcity, other) | Whether the 20 % threshold triggers as often as restaurants want |
| No-shows, with and without a deposit | Whether deposits actually reduce no-shows; the main question for restaurants |
| Walk-ins seated, by day of the week, against the share kept for them | Whether 20 % and 10 % are right |
| Overstay warnings, and next parties moved to another table | How often time bands are too short |
| Idempotent replays, 409 in-flight answers and 422 key reuses | Whether clients retry correctly |
| Availability search latency, p95 | The page diners wait on most |

ADR-0003 adds the deposit and refund metrics, and their alerts.

## 13. Open points

- **The guest session (§8)** depends on how the BFF is built in #34. If the BFF ends up holding a session token per guest, the same rule applies with that token's subject.
- **Gateway route.** The availability endpoint is `GET /api/v1/availability-slots?restaurantId=…&date=…&partySize=…&areaId=…`, owned by booking-service. It needs a gateway route in S8, and the error codes `FR-COMMON-007`, `FR-COMMON-008` and `FR-BOOKING-001` need to be added to the starter.

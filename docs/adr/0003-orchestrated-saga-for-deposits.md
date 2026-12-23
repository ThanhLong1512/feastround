# ADR-0003: Orchestrated saga for deposits

- Status: accepted
- Date: 2026-12-23
- Related: #33, [ADR-0002](0002-exclusion-constraint-over-distributed-locks.md), design doc #42

## Context and problem

Some bookings need a deposit. A restaurant configures the rules: large parties, peak hours, private rooms and special dates. A deposit is also required when few tables are left in a time band, so that a party that books and then cancels does not cost the restaurant a walk-in at the door.

A booking with a deposit crosses two services, each with its own database:

- **booking-service** holds the tables. The exclusion constraint from ADR-0002 guarantees that no two parties get the same table.
- **payment-service** talks to VNPay: it creates the payment, receives the IPN, and asks for refunds.

The flow is long, asynchronous and can fail at every step:

- The diner leaves FeastRound for VNPay and may never come back.
- VNPay confirms a payment by a server-to-server call (IPN). The call can arrive late, more than once, or not at all.
- A pod can die between any two steps.
- Tables must not stay blocked by a diner who walked away, and money must never be lost or kept by mistake.

**The money never passes through FeastRound.** Each restaurant has its own VNPay merchant account. The diner pays the restaurant directly, and FeastRound only integrates the payment technically. Collecting money for others is an intermediary payment service, which needs a licence from the State Bank of Vietnam. So FeastRound cannot pay a refund from its own account: every refund is a call to VNPay on behalf of that restaurant's merchant account.

The project has one developer and one 12 GB node, and it must stay at no cost.

### The business rules (decided 2026-12-23)

| Rule | Value |
|---|---|
| Time to pay after the tables are held | **15 minutes**, the same for every restaurant. It matches the 15-minute e-mail confirmation link. |
| Who refunds | **FeastRound, automatically**, through the VNPay refund API with the restaurant's merchant credentials. |
| Payment confirmed after the hold expired | **Try to hold again.** If a table that fits is free in the same time band and area, confirm the booking. Otherwise, refund in full. |
| Payment when no table is held | **Not possible by design.** The diner can only pay while their tables are held, and the hold always outlives the payment link (see step 3). The refund above is a safety net for a gateway anomaly, not a normal path. |
| The diner cancels | Default policy, which each restaurant can change: **1 hour or more before → full refund; less than 1 hour → the deposit is kept.** A late cut-off gives a diner who cannot come a reason to cancel instead of simply not showing up. The table is then freed while walk-ins and the waitlist can still use it, which matters most on busy nights. |
| The restaurant cancels | Always a full refund. |
| The diner does not come (no-show) | The restaurant keeps the deposit. |

The deposit amount, the cancellation cut-off and the reason a deposit was required are **copied into the booking when the tables are held**. A later change to the restaurant's rules does not change bookings that already exist.

## Decision drivers

- **Money and tables stay correct** through crashes, retries, duplicates and races. Every payment that succeeds ends in exactly one outcome: the booking is honoured, or the deposit is refunded, or it is kept under the policy.
- **State is visible.** When a diner or a restaurant asks "where is my booking?", one row answers it, without reading logs from several services.
- **Timeouts are part of the design**, not an afterthought: the 15-minute window, a late IPN, refund retries, no-shows.
- **It is testable** with plain JUnit, Testcontainers and property-based tests, including the race between a payment and its deadline.
- **Operating cost:** RAM on a 12 GB node, the number of systems one person runs, and no cost.

## Options considered

1. **Choreography.** Each service reacts to the other's events. booking publishes `ReservationHeld`, payment reacts and publishes `PaymentSucceeded`, booking reacts again, and so on.
   - Pros:
     - No coordinator.
     - Each service only knows events, not the other's commands.
   - Cons:
     - **The state of one booking is spread over two services**, so "where is it?" has no single answer.
     - The 15-minute timeout still needs an owner. Whoever owns it becomes a coordinator anyway, only an implicit one.
     - The compensation logic is split, and each new rule touches both services.
     - The services end up depending on each other's events in a cycle. Testing the whole flow needs both services running.
2. **Orchestration in booking-service, with a state machine stored in its database.** booking owns the flow. It sends commands to payment through the outbox and Kafka, and reacts to payment's events. The state and the next deadline of each saga are a row in `saga_instance`, written in the same transaction as the booking.
   - Pros:
     - One place for the flow and its state.
     - Each step is a local transaction, so it survives a crash.
     - Deadlines are rows in a table that a scheduler scans, so they survive restarts as well.
     - The state machine is plain Java and testable without Kafka.
     - No new infrastructure: it uses the outbox (#38) and the idempotent consumer (#39) that the platform needs anyway.
   - Cons:
     - booking-service grows: it holds the flow, not only the tables.
     - booking depends on payment's command contract.
     - Timers, retries and the deadline scanner are code we write and test ourselves.
3. **Temporal**, a durable workflow engine.
   - Pros:
     - Timers, retries, history and a UI are built in.
     - A workflow reads like straight-line code.
     - It scales to many flows.
   - Cons:
     - **One more system to run:** the Temporal server and its own database, about 1–2 GB of the 12 GB node.
     - Upgrades, backups and monitoring for one person on top of everything else.
     - Workflow code must be deterministic and versioned when it changes. That is a new discipline and a new source of production bugs.
     - It hides the outbox, idempotency and compensation that the project exists to build and explain.

Why booking orchestrates, rather than payment: the deadline protects **tables**, and only booking can release or re-take them under the constraint from ADR-0002. payment owns the facts about money (paid, failed, refunded) and reports them. It decides nothing about bookings.

## Decision

We chose **option 2: an orchestrated saga in booking-service, with its state machine in PostgreSQL.** It meets every driver with infrastructure the platform already has. Choreography fails the "state is visible" driver. Temporal costs more to run than this flow is worth on one node.

We revisit the decision when there are more than three long-running flows, or when flows need versioning while instances are in flight. Ordering in phase 2 may bring that. Temporal is the first candidate then.

### States of a booking with a deposit

```mermaid
stateDiagram-v2
    [*] --> AWAITING_DEPOSIT: tables held, payment requested
    AWAITING_DEPOSIT --> CONFIRMED: payment succeeded
    AWAITING_DEPOSIT --> EXPIRED: 15 minutes passed and VNPay says unpaid, or 3 attempts failed
    AWAITING_DEPOSIT --> CANCELLED: payment could not be created, or the diner cancels before paying
    EXPIRED --> CONFIRMED: late payment, a table is free again
    EXPIRED --> REFUND_PENDING: late payment, no table
    CANCELLED --> REFUND_PENDING: payment arrives after the cancellation
    CONFIRMED --> REFUND_PENDING: diner cancels before the cut-off, or the restaurant cancels
    CONFIRMED --> FORFEITED: diner cancels after the cut-off
    CONFIRMED --> NO_SHOW: not checked in 15 minutes after the start
    CONFIRMED --> COMPLETED: checked in
    REFUND_PENDING --> REFUNDED: VNPay refund succeeded
    REFUND_PENDING --> REFUND_FAILED: retries exhausted
    REFUND_FAILED --> REFUNDED: resolved by an operator
    NO_SHOW --> COMPLETED: host checks the party in late
```

Final states: `FORFEITED`, `COMPLETED` and `REFUNDED`. `EXPIRED`, `CANCELLED` and `NO_SHOW` are final unless a late payment arrives or the host checks the party in late.

`FORFEITED` and `NO_SHOW` move no money. The deposit already sits in the restaurant's merchant account, and the booking only records that no refund is owed. Whether the deposit is deducted from the bill is up to the restaurant and its cashier, outside FeastRound.

### Steps, compensations and timeouts

| # | Step | Who | Success | Failure → compensation | Timeout |
|---|---|---|---|---|---|
| 1 | **Hold the tables.** Insert the booking as `AWAITING_DEPOSIT`, its table allocations and the `saga_instance`, with a deadline 15 minutes ahead. Write the `CreateDepositPayment` command to the outbox. All of it is one transaction. | booking | step 2 | Constraint conflict (`23P01`): the diner gets 409 with other free times. Nothing was written, so there is nothing to compensate. | – |
| 2 | **Create the payment.** Record a `PENDING` payment with a new `vnp_TxnRef`. Build the signed VNPay URL for the restaurant's merchant account, expiring at the saga deadline. Publish `DepositPaymentCreated` with the URL. | payment | The diner is redirected to VNPay. The booking page polls the booking until the URL is there, normally within a second. | Merchant not configured or rejected: `DepositPaymentFailed` → booking releases the tables → `CANCELLED`, and the diner sees why. | No reply within 30 s: booking sends the command again (it is idempotent), up to 3 times, then compensates as on failure. |
| 3 | **Wait for the payment.** The IPN is verified: HMAC signature, amount equal to the stored amount, known `vnp_TxnRef`, and the first time this txn is seen. payment records `SUCCEEDED` or `FAILED`, writes the ledger lines and publishes the event. The browser's return URL is never trusted: it only shows a page. | payment | `DepositPaid` → step 4 | The diner cancelled or the card was declined: `DepositPaymentFailed`. The saga stays in `AWAITING_DEPOSIT` and the diner may try again until the deadline, with a new `vnp_TxnRef` each time, up to 3 attempts. Before a new attempt, payment queries VNPay for the previous one, so a payment whose IPN is only slow is not paid twice. After the third failure, the tables are released at once → `EXPIRED`. | The VNPay link expires at the deadline, so VNPay refuses to start a payment after it. **The tables stay held for longer:** at the deadline plus a 2-minute grace for slow IPNs, booking sends `VerifyDepositPayment`, and payment queries VNPay (`querydr`) for every attempt. Paid → step 4. Still processing at the bank → keep the tables and query again every minute, for up to 15 more minutes, then treat it as unpaid. Unpaid → booking releases the tables → `EXPIRED`, and payment marks the attempts `EXPIRED`. |
| 4 | **Confirm.** The booking becomes `CONFIRMED`, and the allocations lose their expiry. `ReservationConfirmed` goes to the outbox, and notification sends the e-mail. | booking | done | – | – |
| L | **Late payment, a safety net.** It happens only if VNPay accepts a payment after its link expired, or reports it as unpaid and later as paid. Because step 3 keeps the tables until VNPay gives a final answer, this should be rare, and it is counted and alerted. payment still records the money as `SUCCEEDED`, because it was paid, and publishes `DepositPaid`. For an `EXPIRED` booking, booking holds again for the same time band and area through the normal allocator and the same constraint. For a `CANCELLED` booking, the diner chose to leave, so nothing is held again. | booking | `CONFIRMED`, and the e-mail says so | No table fits, or the booking was cancelled: `RefundRequested` (full) → `REFUND_PENDING`, and the diner is told. | – |
| C | **Cancel.** Before paying: release the tables → `CANCELLED`. Guest before the cut-off, or restaurant at any time: release the tables, then `RefundRequested` (full). Guest after the cut-off: release the tables → `FORFEITED`. | booking | refund flow, or done | – | – |
| N | **No-show.** Not checked in 15 minutes after the start → `NO_SHOW`, tables released. The host can still check the party in late, which turns the booking back into `COMPLETED`. | booking | done | – | – |
| R | **Refund.** Call the VNPay refund API for the restaurant's merchant account, with an idempotency key per refund request. On success, publish `RefundCompleted` → `REFUNDED`, and the diner is told. | payment | `REFUNDED` | Temporary errors: retry with exponential backoff and jitter. Permanent errors, or retries exhausted: `RefundFailed` → `REFUND_FAILED`, and an alert goes to the platform admin and to the restaurant's manager. Until an operator resolves it, the diner sees "refund in progress". | Retries stop after 24 hours. |

### How the steps stay correct

- **Every step is one local transaction:** the state change plus an outbox row (#38). A message is published only if the change committed, and it is published even if the pod dies right after.
- **Every consumer is idempotent:** a `processed_event` row is written in the same transaction as the effect (#39). Kafka delivers at least once, so duplicates are expected.
- **The payment races its deadline.** `DepositPaid` and the deadline scanner can act on the same saga at the same moment. `saga_instance` has a version column, and every transition is an update that expects both the state it starts from and the version. The loser re-reads the row and takes the path for the state it finds. For example, a `DepositPaid` that loses to `EXPIRED` becomes the late-payment step L. No money is lost in the race, and a table is never given twice: the second hold goes through the constraint again.
- **Deadlines are a column, not timers in memory.** Each booking pod runs the scanner every 5 seconds: `select … where deadline_at < now() for update skip locked limit 100`. Several pods never pick the same row, and a restart loses nothing.
- **One booking keeps at most one payment.** If two attempts both succeed, for example when a slow IPN made the diner pay again, the first `DepositPaid` to be applied counts. Every other successful payment for the same booking is refunded in full at once.
- **Money is stored as whole đồng in `bigint`.** VNPay's amount is that value multiplied by 100, converted only in the VNPay adapter.
- **The restaurant's VNPay credentials** are stored encrypted in payment's database. The key comes from a Kubernetes secret, never from the database. Only `payment_app` can read them, and every use is audited. They never appear in logs or events. The threat model for the deposit flow covers them in detail.

## Consequences

- **Positive:**
  - One row answers "where is my booking?". `GET /api/v1/bookings/{id}` shows the state, and an admin view lists the sagas that are stuck.
  - A pod can die at any point and the flow continues from the stored state.
  - Diners get refunds without anyone at the restaurant doing anything, and late payments become bookings whenever a table is free.
  - Nothing new to run: PostgreSQL, Kafka, the outbox and the idempotent consumer are already part of the platform.
- **Negative / accepted trade-offs:**
  - booking-service holds both the tables and the flow, which makes it the most complex service.
  - The deadline scanner, retries and backoff are our code, and they need their own tests.
  - FeastRound stores every restaurant's VNPay secret. A leak would let an attacker refund that restaurant's payments, so the storage, the access and the audit must be right before the first real restaurant.
  - VNPay restricts the refund API in its sandbox; it has to be enabled by contacting VNPay. Until it is, refunds are proven against the gateway simulator behind the `PaymentGateway` port, and the sandbox is used for payment and `querydr` only.
  - A refund can end in `REFUND_FAILED`, which needs a person. This is rare by design, and it is alerted, not hidden.
- **Follow-ups:**
  - #42: the reservation and deposit design doc, with the Idempotency-Key semantics, every failure mode and the money flow, built on this ADR.
  - #38 the outbox and #39 the idempotent consumer: the building blocks.
  - S9: payment-service, with the VNPay adapter, the simulator, the IPN and `querydr`. Ask VNPay to enable refunds in the sandbox at the start of S9.
  - S10: the booking saga, steps 1–4 and L.
  - S11: cancellations, no-shows and refunds (steps C, N and R).
  - The threat model of the deposit flow, including how merchant credentials are stored and rotated.

## Validation

The saga is proven by tests that run in CI and can fail:

1. **Property-based test of the state machine** (jqwik): generated sequences of `DepositPaid` (including two successful attempts for one booking), `DepositPaymentFailed`, duplicate events, deadline ticks, cancellations and refund results, in any order. After every sequence, these must hold:
   - a booking is `CONFIRMED` or `COMPLETED` only if a payment for it `SUCCEEDED`;
   - every `SUCCEEDED` payment ends in exactly one of: kept by an honoured booking (`CONFIRMED`, `COMPLETED`, `NO_SHOW`, `FORFEITED`), `REFUNDED` or `REFUND_FAILED`, and a booking keeps at most one;
   - a payment is never refunded twice;
   - an `EXPIRED` or `CANCELLED` booking holds no table.
2. **The race:** `DepositPaid` and the deadline scanner fire on the same saga at the same moment, 1,000 times against PostgreSQL in Testcontainers. Every run must end in a valid state with the invariants above. A control run without the version check must break them, to prove the test can see the race.
3. **Duplicates:** VNPay sends the same IPN three times. There must be one ledger entry, one confirmation e-mail and one state change.
4. **Crash:** kill the booking pod between steps 1 and 2, and between steps 3 and 4 (chaos test, S10). The saga must finish after the restart, with no lost table and no lost payment.
5. **Measured in production:**
   - the share of deposits paid within 15 minutes;
   - late payments (expected to be near zero) and how many became bookings;
   - cancellations by how long before the booking they came, to tune the 1-hour default;
   - refunds by outcome;
   - the time from `RefundRequested` to `REFUNDED`.

   Alerts fire for any saga still in a non-final state 5 minutes past its deadline, and for any `REFUND_FAILED`.

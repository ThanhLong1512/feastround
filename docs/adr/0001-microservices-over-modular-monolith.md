# ADR-0001: Microservices over a modular monolith

- Status: accepted
- Date: 2026-12-18
- Related: #26

## Context and problem

FeastRound lets restaurants and drinking places take reservations and deposits, and later run orders, payments and the floor. One developer builds it, about 12 hours a week. Everything has to run for free: on a laptop with 16 to 24 GB of memory, and later on one small ARM server.

The project has two goals. It should become a product that works. It should also show, with working code and measurements, how to handle the problems that come with distributed systems: keeping data consistent across services, publishing events reliably, retrying safely and tracing one request through many processes.

The question is how to split the backend.

## Decision drivers

- Make the distributed-system problems real, not simulated: sagas, the transactional outbox, idempotent consumers, tracing across services.
- Clear ownership of data, so that no service reads another service's tables.
- One person must be able to build, run and debug the whole system.
- It must fit in the memory of a laptop and a small free server.
- Being honest about what a real team at this scale would do.

## Options considered

1. **Modular monolith:** one deployable application split into modules with strict boundaries, checked by tests.
   - Pros: the right default for a team this size. One process to run, debug and deploy. Transactions across modules are trivial. Much less memory.
   - Cons: the hard parts this project exists to show would not happen. A local transaction replaces the saga; a method call replaces the event.
2. **Microservices with a fixed, small set of services:** five core services (restaurant, booking, payment, floor, notification) and a gateway. Each has its own database schema and talks to the others through REST and Kafka.
   - Pros: sagas, outbox, idempotency and tracing become necessary, so they get built and tested for real. Boundaries are enforced by the network and by separate schemas. Each service is deployed on its own.
   - Cons: more to operate, more memory, slower local setup. Failures between services have to be designed for. Changes across services take more work.
3. **Monolith first, split later:** build a modular monolith now, and extract services when a reason appears.
   - Pros: the path most real teams should take.
   - Cons: for a solo project with no traffic, the reason to split never comes on its own. The split would happen anyway, only later and as a rewrite.

## Decision

We chose **option 2: microservices with a fixed, small set of services**.

To be clear: **a real team building this product at this scale should start with a modular monolith (option 1).** Nothing in today's traffic or team size calls for separate services.

This project accepts the cost because building and measuring distributed-system patterns is one of its goals. Those patterns only appear once there is a real network boundary. To keep the cost under control:

- Services are split by business capability (bounded context), not by table. The set is fixed at five core services and a gateway. Two read-only services (search, analytics) may come later. No new service is added without a new ADR.
- Every service starts from the same template: `platform-starter` for errors, logging, security, tenancy and the outbox, and `platform-test` for shared architecture and integration tests. Most of the per-service cost is paid once.
- Each service keeps a hexagonal structure inside (domain, application, adapters). Merging services back into one deployable stays a packaging change, not a rewrite.
- All code lives in one repository with one build, so a change across a contract and two services is still a single pull request.

## Consequences

- Positive: sagas, the outbox, idempotent consumers and distributed tracing are needed, so they are built and tested against real failures.
- Positive: data ownership is enforced by separate schemas and database roles, not by convention.
- Negative: memory use is higher. Each JVM service needs a few hundred MB, so local profiles and resource limits are required from the start.
- Negative: more moving parts to debug. Without tracing, finding the cause of a failure across services is slow, so tracing is part of the first end-to-end flow.
- Negative: local setup is heavier. `make up` must stay fast, and CI builds only the modules a change touches.
- Follow-ups: the platform starter (#24) and the booking service template (#25).

## Validation

We review this decision at the end of each phase, and earlier if any of these happens:

- Work on shared plumbing takes more than a third of a sprint, twice in a row.
- The system no longer fits the memory budget of the laptop or the server.
- A change regularly has to touch three or more services at the same time, which means the boundaries are wrong.

If the decision is reversed, services are merged back into one deployable through their hexagonal ports, and a new ADR replaces this one.

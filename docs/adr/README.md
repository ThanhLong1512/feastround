# Architecture decision records

An ADR records one decision that is hard to reverse: the context, the options, the choice and its cost. Together they explain why the system looks the way it does.

## Index

| ADR | Decision | Status |
|---|---|---|
| [0001](0001-microservices-over-modular-monolith.md) | Microservices over a modular monolith | accepted |
| [0002](0002-exclusion-constraint-over-distributed-locks.md) | Exclusion constraint over distributed locks | accepted |
| [0003](0003-orchestrated-saga-for-deposits.md) | Orchestrated saga for deposits | accepted |
| [0004](0004-shared-schema-multi-tenancy-with-forced-rls.md) | Shared-schema multi-tenancy with forced row-level security | accepted |
| [0005](0005-bff-sessions-with-openid-client-and-valkey.md) | BFF sessions with openid-client and Valkey | accepted |

## Writing one

1. Copy [the template](0000-template.md) to `NNNN-short-title.md`, using the next free number.
2. Open an issue with the ADR form first, and link it in the `Related` line.
3. Compare at least two real options, and write down what the choice costs.
4. Merge it as `proposed` or `accepted`, and add it to the index in the same pull request.

ADRs are not edited after they are accepted, except for typos and links. To change a decision, write a new ADR, and set the old one to `superseded by ADR-NNNN`.

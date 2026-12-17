# Self-review checklist

Go through this on the GitHub diff before merging. Skip lines that do not apply.

- [ ] Does the change do only what the title says? Anything unrelated → separate PR.
- [ ] Names reveal intent; no dead code, no commented-out code, no TODO without an issue.
- [ ] Domain layer has no Spring / infrastructure imports (ArchUnit passes, but read it too).
- [ ] Every write path: authz, validation, idempotency, transaction boundary is where I think it is.
- [ ] Failure paths: timeout, retry only if idempotent, what happens on crash mid-way?
- [ ] Concurrency: what if two requests do this at the same time? Is there a test?
- [ ] Money: integer minor units, rounding rule, ledger balanced.
- [ ] Tenancy: can tenant A see or change tenant B's data through this path?
- [ ] Logs carry traceId / tenantId, contain no PII; metrics have bounded cardinality.
- [ ] Migration is backward compatible with the previous release.
- [ ] Tests fail for the right reason if I break the code (try one quick mutation by hand).
- [ ] I can explain every line in an interview.

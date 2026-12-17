## What
<!-- One or two sentences. What changes for the user or the system? -->

## Why
Closes #<issue>
<!-- Context and the problem being solved. Link design doc / ADR if any. -->

## How
<!-- Key decisions and trade-offs. Point reviewers to the files that matter most. -->

## How was it tested?
- [ ] Unit / property-based
- [ ] Integration (Testcontainers)
- [ ] Contract (Pact / oasdiff)
- [ ] E2E (Playwright)
- [ ] Manually on staging — steps:
<!-- Paste evidence: test output, screenshots, trace link, numbers. -->

## Risk and rollback
- Risk level: low / medium / high
- Rollback: revert this PR | revert gitops promotion | feature flag `<name>` off
- Data migration: none | expand step | contract step (expand shipped in #<pr>)

## Checklist
- [ ] Title follows Conventional Commits (`type(scope): summary`)
- [ ] API / event schemas updated and clients regenerated (or N/A)
- [ ] Logs (no PII), metrics and spans for new paths
- [ ] New tables: `tenant_id` + RLS policy + cross-tenant test (or N/A)
- [ ] Docs updated: ADR / design / runbook / README (or N/A)
- [ ] Self-review done after cooling-off (M/L PRs)

<!-- Fill only if the PR has a risk/* label -->
## Extra checks
- [ ] `risk/money`: amounts are integers in minor units; ledger stays balanced; idempotent on retry
- [ ] `risk/security`: authz enforced server-side; input validated; secrets not logged
- [ ] `risk/breaking-api`: new version path or deprecation headers; oasdiff reviewed
- [ ] `risk/data-migration`: tested on a copy of staging data; backward compatible

## AI assistance
none / partial / substantial — <!-- what was generated, what was hand-written -->

## Screenshots / GIF (UI changes)

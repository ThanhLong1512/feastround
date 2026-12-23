# Working agreement

One person does the work, but each change follows the path it would take in a team.

## Issue flow

`Backlog` → `Ready` → `In progress` → `In review` → `Done`

At most 2 issues in progress and 3 in review.

## Definition of Ready

- The issue says why the work is needed.
- Acceptance criteria can be checked.
- The size is L or smaller (at most 8 hours); larger work is split.
- Dependencies are listed, and any required design document or ADR is merged.
- The test layers are named, and the type, area, priority and size labels are set.

## Branches and commits

- `main` is the only long-lived branch. Feature branches last two working days or less.
- `main` changes only through a pull request, merged with squash.
- Commits are signed and use the GitHub `noreply` address.
- Scopes: `booking`, `payment`, `floor`, `restaurant`, `notification`, `gateway`, `search`, `analytics`, `platform`, `api`, `web`, `infra`, `deploy`, `ci`, `deps`, `docs`, `release`.

## Pull requests

- Open as a draft early; mark ready once CI is green.
- Keep changes under 400 lines, not counting generated code, lockfiles and templates.
- Link the issue with `Closes #<number>`. This is required for `feat`, `fix`, `perf` and `refactor`.
- A single-commit pull request opened on GitHub takes its title and description from the commit, so write the commit body as the description and end it with `Closes #<number>`. The commit-msg hook keeps the first line to 72 characters, which GitHub would otherwise cut. The template in `.github/PULL_REQUEST_TEMPLATE/default.md` is not filled in by itself; add `?template=default.md` to the compare URL to use it.
- Review twice: once when opening, and again at least 12 hours later for size M and L.
- If a merged change breaks staging, revert it first and fix it afterwards.
- Releases come from the release pull request that release-please keeps open; see [releasing](releasing.md).

## Checks

| Check | Passes when | Blocks merging |
|---|---|---|
| `ci-gate` | the affected Java modules build and pass their tests, a changed local infrastructure starts and passes `make smoke`, and changed API specs pass the style rules with no unmarked breaking change; jobs that are not needed are skipped | yes |
| `pr-title` | the title follows Conventional Commits with a known type and scope | yes |
| `pr-description` | the description is filled in: no empty template, no `#<issue>` placeholder | yes |
| `gitleaks` | no secret is found in the code or its history | yes |
| `dependency-review` | no new dependency has a high or critical vulnerability, or an AGPL or SSPL licence | yes |
| `linked-issue` | a `feat`, `fix`, `perf` or `refactor` closes an issue | no |

After a merge, `main` is always built in full. `make verify` and `make api` run the same checks locally, and the git hooks from `make hooks` run the secret, formatting and commit message checks before each commit.

## Definition of Done

- Every acceptance criterion is met, with evidence in the pull request.
- Tests exist at the right layer and CI is green.
- API and event schemas, documentation and ADRs match the change.
- New write paths check authorization, validate input and are idempotent.
- New tables carry `tenant_id`, a row-level security policy and a cross-tenant test.
- Logs contain no personal data.
- The change works on staging, once staging exists.

## AI assistance

AI tools may help with code, tests and documentation. The pull request states how much. Nothing is merged that the author cannot explain line by line.

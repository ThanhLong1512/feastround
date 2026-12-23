# Secrets and private data handling

This repository is public. Anything committed, pushed, logged by CI or baked into an image
is public forever, even after it is deleted, because of forks, caches and mirrors.

## 1. Where each kind of value lives

| Value | Lives in | Never in |
| --- | --- | --- |
| Local dev defaults (local Postgres password, Keycloak admin for the local container, Keycloak client secrets, the demo user password) | `.env` (git-ignored), copied from `.env.example` | Code, `application.yml`, the realm files in `deploy/keycloak/realm` (they reference `$(env:NAME)` only) |
| Sandbox credentials (VNPay sandbox, SMTP, Cloudflare tokens) | the password manager → local `.env`; CI: GitHub Environment secrets | `.env.example`, issues, PRs, chat |
| Staging / production secrets | Sealed Secrets (`*.sealed.yaml`, encrypted, committed to `feastround-gitops`) | Plain Kubernetes `Secret` manifests, `.env` |
| Sealed Secrets controller private key backup | the password manager (attachment) | Any repository, any laptop folder that syncs to a cloud drive |
| OCI API key, kubeconfig for production | Main development machine only (`~/.oci`, `~/.kube`), plus the password manager | Secondary machine, repositories |
| Terraform state | OCI Object Storage bucket (private) | Git |
| CI deploy credentials | GitHub Environments (`staging`, `prod`) with OIDC where possible | Repository-level secrets used by every workflow |

## 2. `.env` conventions

- Only `*.example` templates are committed. Real files (`.env`, `.env.local`, `.env.*`) are ignored.
- Names are `UPPER_SNAKE_CASE`, grouped by component, each group commented.
- A real credential has an **empty** value in the template; the application fails at startup if it is missing (no silent fallback).
- Local defaults are obviously fake (`local-dev-only-change-me`) so a leak of them is harmless and easy to spot.
- Spring Boot reads environment variables (relaxed binding). `application.yml` references them as `${BOOKING_DB_APP_PASSWORD}` with no default for secrets.
- Next.js: variables prefixed `NEXT_PUBLIC_` are shipped to the browser. **Never** put a secret in a `NEXT_PUBLIC_` variable. Server-only values have no prefix and are read only in server code (BFF).
- Each app with its own variables has its own template (for example `apps/web/.env.example`).

## 3. Layers that stop a leak

1. `.gitignore` and `.dockerignore` keep secret files out of commits and images.
2. Pre-commit hook (lefthook + gitleaks) blocks a commit that contains a secret.
3. GitHub push protection blocks known token formats at push time.
4. CI `gitleaks` job scans every PR and is a required check.
5. CI logs: never `echo` a secret, never enable shell tracing (`set -x`) in steps that use secrets; workflows triggered by forks get no secrets (`pull_request`, not `pull_request_target`).

## 4. What else must not be published

- Personal data: no real names, phone numbers or emails in seed data, tests, screenshots or logs. Use generated fake data.
- Screenshots and GIFs in PRs and README: crop to the app; no browser tabs, bookmarks, notifications or other windows.
- Nothing from any employer: no code, names, documents or screenshots.
- Commit identity: GitHub `noreply` email only (see S0-02).

## 5. If a secret leaks

1. **Revoke or rotate it first**, immediately. Removing it from git does not make it safe.
2. Check provider logs for misuse.
3. Remove it from history only if needed (`git filter-repo`), then force-push with the ruleset temporarily relaxed, and record why.
4. Write a short postmortem in `docs/postmortems/`.

# Contributing

This is a solo project with [all rights reserved](LICENSE). Bug reports and ideas are welcome as issues. Please open an issue before sending code: outside pull requests are not accepted at the moment.

## Local setup

1. Install [mise](https://mise.jdx.dev/getting-started.html) and [activate it](https://mise.jdx.dev/getting-started.html#activate-mise) in your shell.
2. In the repository root run `mise trust` and `mise install`. This installs the exact versions in `mise.toml`.
3. Run `make hooks` once. Before each commit, git then checks for secrets and formatting, and checks the commit message.
4. Start Docker, then run `make up` for the local infrastructure (PostgreSQL, Kafka, Valkey, Mailpit) and `make smoke` to check it. `make up PROFILES=full` adds Keycloak.
5. Run `make verify` to build everything. Integration tests start their own PostgreSQL in Docker. `make api` checks the API specs, and `make client` generates the TypeScript API client and type-checks it.
6. Run a service against the local infrastructure with `make run SERVICE=booking`. `make help` lists the other commands.

On Windows, work inside WSL2 and keep the clone in the Linux file system.

## Workflow

1. Start from an issue that is ready: clear reason, acceptance criteria, at most 8 hours of work.
2. Create a branch from `main` named `<type>/<issue>-<short-slug>`, for example `feat/42-hold-table`.
3. Commit with a signature. Never commit secrets; read [docs/security/secrets.md](docs/security/secrets.md) first.
4. Open a pull request and fill in the template.
5. Review your own diff with the [checklist](docs/process/self-review.md), resolve every conversation, then squash and merge.

## Pull request titles

The title becomes the commit on `main`, so it follows [Conventional Commits](https://www.conventionalcommits.org/):

```
feat(booking): hold a table for ten minutes
```

- **Types:** `feat`, `fix`, `perf`, `refactor`, `test`, `docs`, `build`, `ci`, `chore`, `revert`
- **Breaking change:** add `!` after the scope and a `BREAKING CHANGE:` paragraph in the description

Scopes and the full rules are in the [working agreement](docs/process/working-agreement.md).

## Architecture decisions

Decisions that are hard to reverse are recorded as [ADRs](docs/adr/README.md).

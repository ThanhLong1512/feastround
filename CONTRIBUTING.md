# Contributing

This is a solo project with [all rights reserved](LICENSE). Bug reports and ideas are welcome as issues. Please open an issue before sending code: outside pull requests are not accepted at the moment.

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

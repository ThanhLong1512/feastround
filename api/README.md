# API contracts

The HTTP APIs of FeastRound are written down as OpenAPI 3.1 specs before they are built. Web and mobile clients depend on them, so a change that breaks them must be deliberate.

```
api/
├── openapi/
│   └── common.yaml      shared schemas, parameters and responses
├── .spectral.yaml       style rules
├── functions/           custom Spectral functions
└── testdata/valid.yaml  a spec that passes every rule, used by the rule tests
```

Each service adds `openapi/<service>.yaml` in the sprint that builds its first endpoint, and references the shared definitions with `$ref: 'common.yaml#/components/...'`.

## Checks

```bash
mise install                 # spectral and oasdiff, pinned in mise.toml
make api                     # lint the specs and test the rules
make api BASE=origin/main    # also look for breaking changes against main
```

In CI the `api` job runs when a file under `api/` changes and compares every spec with the base branch of the pull request. It is part of `ci-gate`.

## Conventions

| Rule | What it asks | Why |
|---|---|---|
| `fr-paths-versioned` | paths start with `/api/v1/` | the gateway routes by version, and v2 can live next to v1 |
| `fr-paths-kebab-case` | `/api/v1/table-groups/{tableGroupId}` | one style across all services |
| `fr-paths-plural-collections` | `/bookings/{bookingId}`, not `/booking/{bookingId}` | a segment before an id names a collection |
| `fr-errors-problem-json` | 4xx and 5xx responses use `application/problem+json` only | the platform starter answers every error that way |
| `fr-errors-problem-schema` | error bodies use `Problem` | clients translate and act on `code`, never on `title` or `detail` |
| `fr-lists-not-bare-arrays` | lists return a `Page` | a bare array cannot grow a field or be paginated later without breaking clients |
| `fr-pages-take-page-and-size` | an operation that returns a `Page` accepts `page` and `size` | no client can load an unbounded list |
| `fr-bodies-have-examples` | every request and response body has an example | the docs show real data and contract tests start from it |
| `fr-money-is-not-float` | amounts use `Money`: an integer in the minor unit and a currency | floating-point numbers lose money; VND has no minor unit, so `150000` is 150,000 VND |
| `operation-operationId` | every operation has a unique `operationId` | generated clients name their methods after it |

The rules from Spectral's `spectral:oas` recommended set apply too. A warning fails the check: a rule that is only advice is turned off in `.spectral.yaml`, with the reason next to it.

## Errors and languages

`title` and `detail` are in English and meant for developers. Clients show users a message chosen by `code` (`FR-<AREA>-<NNN>`) in their own language, Vietnamese or English. The codes in the examples of `common.yaml` for authentication and bookings are placeholders until those areas define them.

## Breaking changes

[oasdiff](https://github.com/oasdiff/oasdiff) compares each spec with the base branch and fails on a breaking change, such as a removed response field, a new required request field or a deleted endpoint. Deleting a whole spec counts too.

When a breaking change is intended, mark the pull request title with `!` as in Conventional Commits (`feat(booking)!: ...`) and describe the migration for clients in the description. The check then reports the change and passes.

# API contracts

The HTTP APIs of FeastRound are written down as OpenAPI 3.1 specs before they are built. Web and mobile clients depend on them, so a change that breaks them must be deliberate.

```
api/
├── openapi/
│   ├── common.yaml      shared schemas, parameters and responses
│   └── restaurant.yaml  restaurant-service
├── .spectral.yaml       style rules
├── functions/           custom Spectral functions
└── testdata/valid.yaml  a spec that passes every rule, used by the rule tests
```

Each service adds `openapi/<service>.yaml` in the sprint that builds its first endpoint, and references the shared definitions with `$ref: 'common.yaml#/components/...'`.

## From spec to code

The spec comes first; code on both sides is generated from it and never edited by hand.

```
api/openapi/restaurant.yaml
 ├─▶ restaurant-service   openapi-generator (Maven): RestaurantsApi interface and API models in target/,
 │                        the controller implements the interface
 └─▶ packages/api-client  orval: typed functions and TanStack Query hooks (useGetRestaurant) in src/generated/
```

1. Change the spec, then run `make api`.
2. Build the service (`make verify MODULES=services/restaurant-service`). A changed field name or type no longer
   compiles until the controller follows it.
3. Run `make client`. `src/contract.check.ts` uses the client the way a page would, so the same change fails
   `tsc` until the web code follows it.

A service opts in with one property in its `pom.xml`, `<feastround.api>restaurant</feastround.api>`, and the plugin
entry; [service-parent](../platform/service-parent/pom.xml) holds the generator settings. Two of them matter when
reading the code:

- API models are classes with named setters (`new Restaurant().id(..).name(..)`), not records. A record constructor
  takes fields by position, so a reordered or renamed field in the spec could still compile and put a value in the
  wrong field.
- The API models live in `adapter.in.web.api`, apart from the domain. The controller maps between them, so a change
  to the public API is never a side effect of a domain change.

Every shared schema in `common.yaml` has a `title`. Without it the generators name a referenced schema after the
place it is used (`PriceRangeMin` instead of `Money`).

### Contract tests

Generated code fixes the shape a service compiles against, not what it sends: a phone number without `+84`, a
missing required field or an undocumented status still compile. `ApiContract` in platform-test checks real answers
against the spec:

```java
private static final ApiContract CONTRACT = ApiContract.of("restaurant");

var result = mvc.get().uri("/api/v1/restaurants/{id}", id).exchange();
CONTRACT.assertFollowed(result);   // status, headers and body as the spec declares them
```

Use it on the answers each endpoint test already gets, errors included.

## Checks

```bash
mise install                 # spectral and oasdiff, pinned in mise.toml
make api                     # lint the specs and test the rules
make api BASE=origin/main    # also look for breaking changes against main
```

In CI the `api` job runs when a file under `api/` or the TypeScript client changes. It compares every spec with the base branch of the pull request, then generates the client and type-checks it (`make client`). It is part of `ci-gate`. A changed service spec also builds that service in the `java` job; a change to `common.yaml` builds every service.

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

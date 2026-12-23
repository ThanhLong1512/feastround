# Keycloak realm as code

The `feastround` realm is described in files and applied by [keycloak-config-cli](https://github.com/adorsys/keycloak-config-cli). Nobody configures it by clicking in the Keycloak console: anything changed there by hand is put back, or removed, on the next import.

| File | Applied | Contains |
|---|---|---|
| `realm/10-feastround.yaml` | locally **and** in the cluster | Realm settings, roles, the user profile, the `feastround` client scope, the clients |
| `realm/local/20-local-only.yaml` | locally only | The `dev-cli` client and the demo users |

Locally, `make up PROFILES=full` runs two one-shot jobs after Keycloak is healthy, and waits for both:

1. **`keycloak-config`** imports `realm/*.yaml`, fully managed. A client or scope it created earlier and that is no longer in the files is deleted. The cluster runs exactly this job.
2. **`keycloak-config-local`** imports `realm/local/*.yaml`. It never deletes anything and keeps no import state. Two fully managed imports would each delete what the other created: this was tried, and it removed every client.

## What a token carries

| Claim | Who has it | Where it comes from |
|---|---|---|
| `realm_access.roles` | everyone | `diner` for every account (default role); `host`, `manager` or `platform-admin` set by an administrator |
| `tenant_id` | host, manager | User attribute. Only an administrator can set it, so a user can never move into another tenant |
| `restaurant_id` | host | User attribute: the one restaurant (branch) whose counter the host works |
| `aud` | every token | Contains `gateway`. Services reject tokens that are not meant for FeastRound |

The tenant claims are added to **access tokens only**, by the `feastround` client scope. ID tokens stay small. Services take the tenant from these claims and never from a request header.

Tokens live **5 minutes**. A session lasts at most 10 hours, one shift at the counter, and ends after 30 minutes without activity. Each refresh token works once.

## Clients

| Client | Kind | Used by |
|---|---|---|
| `web-bff` | confidential, authorization code + PKCE (S256) | The Next.js backend-for-frontend: the only way a browser signs in |
| `gateway` | audience only, no sign-in | Named in `aud` |
| `booking-service`, `restaurant-service`, `payment-service`, `floor-service`, `notification-service` | service account (client credentials) | Calls between services. No roles yet: each gets what its first call needs |
| `dev-cli` | public, password grant, **local only** | `make token` and Bruno |

## Locally

```
make up PROFILES=full                  # Keycloak on http://localhost:8180, admin console with KC_BOOTSTRAP_ADMIN_*
make token AS=host.q1                  # an access token, for curl or Bruno
make token AS=manager CLAIMS=1         # the decoded claims
make smoke                             # also checks roles, tenant claims, audience and token lifetime
```

Demo users all use `DEMO_USER_PASSWORD` from `.env`. They belong to one tenant, "Quán Nhậu Demo" (`01940000-0000-7000-8000-000000000001`), with two restaurants, `…0101` and `…0102`:

| User | Roles | Tenant | Restaurant |
|---|---|---|---|
| `diner@demo.local` | diner | – | – |
| `host.q1@demo.local` | diner, host | demo | `…0101` |
| `manager@demo.local` | diner, manager | demo | – |
| `admin@demo.local` | diner, platform-admin | – | – |

E-mails such as "verify your address" go to Mailpit: http://localhost:8025.

## Changing the realm

1. Edit the YAML, then run `make up PROFILES=full` again. The import runs on every start, and an unchanged realm is a no-op.
2. **Only keys that keycloak-config-cli knows are applied. An unknown key is ignored without an error**, and that happened twice while this was built:
   - `userProfile`: the user profile is now the `UserProfileProvider` component holding JSON, which is how Keycloak exports it;
   - `defaultRole`: the default role is now a composite in `roles.realm`.

   After a change, prove it with `make token AS=… CLAIMS=1` or a check in `deploy/local/smoke.sh`, never by reading the file.
3. Secrets are written as `$(env:NAME)`. Locally they come from `.env`, and in the cluster from a sealed secret. Never write a value into the YAML.
4. When the Keycloak image changes, move the `keycloak-config-cli` tag (`<cli>-<keycloak>`) to the same Keycloak version.

## Not yet

- **Google sign-in:** it needs real OAuth credentials.
- **Staff accounts created by a manager** from the FeastRound admin pages: this needs a service account that may manage only its own tenant's users. It comes with the restaurant settings work (S7), possibly with Keycloak Organizations.
- **A FeastRound theme for the sign-in pages** (S3, with the web app).

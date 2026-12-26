# ADR-0005: BFF sessions with openid-client and Valkey

- Status: accepted
- Date: 2026-12-26
- Related: #34, [ADR-0004](0004-shared-schema-multi-tenancy-with-forced-rls.md), [deploy/keycloak](../../deploy/keycloak/README.md)

## Context and problem

The web app is a Next.js backend-for-frontend (BFF). People sign in through Keycloak with the `web-bff` client, which is confidential, uses the authorization code flow and requires PKCE (S256). The BFF then calls the gateway with the user's access token.

**Browser JavaScript must never be able to read a token.** A script injected through one XSS bug could otherwise send a host's token anywhere, and with it the guests of a restaurant. So the tokens stay on the server, and the browser holds only a cookie that JavaScript cannot read.

What makes this harder:

- **Access tokens live 5 minutes** and a session lasts up to 10 hours, so the BFF refreshes tokens many times in a session.
- **Each refresh token works once.** Keycloak treats a second use as theft: it rejects it and ends the whole session.
- **Pages are React Server Components.** Most token use happens while a page renders, and Next.js does not let a Server Component set a cookie.
- An access token carries roles and tenant claims and is about 1.5 KB. With the refresh token and the ID token, a session holds about 4 KB of tokens.
- Valkey already runs locally and in the cluster. There is no budget for anything new.

The issue asked for a time-boxed spike of three libraries before choosing.

## Decision drivers

- Tokens are never readable by browser JavaScript, and never in page HTML.
- **Refresh must keep working on every page load**, wherever the token is used: Server Components, Route Handlers, Server Actions.
- Logout ends the Keycloak session too, not only the app's cookie.
- The library is small, maintained and focused on OpenID Connect. FeastRound has one identity provider and keeps no user table in the web app.
- Small cookies: they travel with every request, images and scripts included.

## Options considered

1. **Auth.js (`next-auth` 5.0.0-beta.32)** with its Keycloak provider. The session is a JWT encrypted into a cookie (JWE); the tokens go into it in the `jwt` callback.
   - Pros: the best-known name; little code to sign in.
   - Cons: v5 is still a beta, and since 2025 the project is maintained by the Better Auth team for security fixes only. Refresh is code you write in the `jwt` callback. Tokens in the cookie make it 5.4 KB, split over two cookies. **In the spike, refresh failed**: a page rendered after expiry could not save the new tokens, so every load after the first 5 minutes called the API with an expired token (401).
2. **Better Auth 1.7.32** with the generic OAuth plugin's Keycloak helper, in stateless mode (no database: session and account data in encrypted cookies).
   - Pros: active, many features (passkeys, organizations, two-factor) that FeastRound would get from Keycloak anyway.
   - Cons: built around its own user and account tables; without a database the cookies reach 6.7 KB over four cookies. **In the spike, refresh worked once**: the new refresh token could not be saved from a page, the next load sent the used one again, and Keycloak ended the session (`Maximum allowed refresh token reuse exceeded`). The page then failed with 500, and logout without an ID token left the Keycloak session alive.
3. **openid-client 6.9.1 with sessions in Valkey.** openid-client is a certified OpenID Connect relying party library, by the author of `jose` and of the code Auth.js uses inside. The BFF stores the tokens in Valkey under a random session id; the cookie holds only that id.
   - Pros: refresh writes to Valkey, which works from any server code, pages included. A 61-byte cookie. Logout and revocation delete one key. No user table, nothing it does that FeastRound does not need.
   - Cons: about 150 lines are ours instead of a library's: the login, callback and logout routes, the session store, refresh, and CSRF checks. Valkey becomes part of every signed-in request.

### Spike

Three minimal Next.js 16.5 apps against the local Keycloak (`make up PROFILES=full`), driven by the same script as a browser would be: sign in on the Keycloak form as `host.q1`, render a page that calls an API with the access token, wait 310 s, render it three more times, log out, then start a login again.

| | openid-client + Valkey | Auth.js v5 | Better Auth (stateless) |
|---|---|---|---|
| Sign in, page calls API | 200 | 200 | 200 |
| App cookies after sign-in | 1 cookie, 61 B | 2 + 2 chunks, 5.4 KB | 4 cookies, 6.7 KB |
| Token readable by JavaScript or in HTML | no | no | no |
| 1st load after expiry | 200, refreshed | 401 | 200, refreshed |
| 2nd and 3rd load | 200, refreshed each time | 401 | 500: refresh token reused, Keycloak ended the session |
| Logout ends the Keycloak session | yes | yes | no (ID token lost with the session) |

Both libraries could be made to work, by moving refresh into the Next.js proxy (middleware) for every request, or by giving Better Auth a database. Each workaround rebuilds the piece of option 3 that matters, on top of a library whose defaults point the other way.

## Decision

We chose **openid-client with sessions in Valkey (option 3)**, because it is the only option whose refresh kept working on every page load with Keycloak's one-time refresh tokens, and it keeps the cookie to a session id.

How it works:

- **Login.** `GET /auth/login` creates the state, nonce and PKCE verifier, stores them in Valkey for 10 minutes, and redirects to Keycloak. `GET /auth/callback` takes them back once (`GETDEL`, so a state cannot be replayed), exchanges the code, verifies the ID token and creates the session.
- **Session.** The id is 32 random bytes. Valkey stores the session under `SHA-256(id)`, so a copy of Valkey's data holds no usable cookie value. The session holds the tokens, the user's id, name and roles, and the absolute expiry. It ends after 30 minutes without activity and after 10 hours in any case, like the Keycloak session.
- **Cookie.** `__Host-fr-session`: `HttpOnly`, `Secure`, `SameSite=Lax`, `Path=/`, no `Domain`. A new id is issued at every login.
- **Refresh.** When the access token expires within 30 seconds, the BFF refreshes it. A lock per session in Valkey (`SET NX` with a short expiry) makes concurrent requests wait for one refresh instead of each sending the same refresh token. A failed refresh ends the session.
- **Logout.** `POST /auth/logout` deletes the session and redirects to Keycloak's end-session endpoint with `id_token_hint`, so the Keycloak session ends too.
- **CSRF.** `SameSite=Lax` keeps the cookie off cross-site POSTs. On top of it, every request that changes state must come with an `Origin` header equal to the app's own; Server Actions get this check from Next.js, and Route Handlers get it from one shared guard. GET never changes state.
- **API calls.** Server code asks the session for a valid access token and calls the gateway with it. The browser calls only the BFF.

## Consequences

- Positive:
  - Tokens exist only in the BFF's memory and in Valkey, never in the browser.
  - Refresh, logout and revocation all work from any server code, and a session can be ended from outside by deleting a key, for example after a password reset.
  - Requests carry a 61-byte cookie instead of 5–7 KB.
- Negative / accepted trade-offs:
  - The security-relevant code is ours. It is covered by unit tests, by tests against a real Keycloak, and by the same expiry scenario as the spike.
  - Every signed-in request reads Valkey. If Valkey is down, users are signed out. The cluster runs Valkey with persistence, which is enough for one node.
  - No social login or passkeys from a library. If they come, Keycloak provides them, and the BFF does not change.
- Follow-ups:
  - #34 builds this in `apps/web`.
  - Keycloak back-channel logout to end BFF sessions when an administrator ends a Keycloak session (a new issue, after #34).

## Validation

- An end-to-end test signs in through the real Keycloak, waits for the access token to expire and loads protected pages several times in a row, in parallel too, without a refresh-token reuse error.
- A test asserts the cookie flags and that no response body or JavaScript-readable cookie contains a token.
- A test sends a state-changing request with another `Origin` and expects 403.
- After logout, starting a login again asks for the password.

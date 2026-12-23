# Releasing

Releases are cut by [release-please](https://github.com/googleapis/release-please), usually once at the end of a
sprint. Nobody picks a version number or writes release notes by hand.

## How it works

1. Every merge to `main` runs the [release workflow](../../.github/workflows/release.yml). release-please reads the
   Conventional Commit titles since the last release and keeps **one release pull request** open and up to date: the
   next version, the `CHANGELOG.md` entry, and that version in every `pom.xml`.
2. Merging more pull requests only updates it. Ten `feat` pull requests in a sprint still make one release.
3. Merging the release pull request tags `vX.Y.Z` and publishes the GitHub Release with the changelog.

| Commit type | Next version from 0.2.0 | In the changelog |
|---|---|---|
| `feat` | 0.3.0 | Features |
| `fix`, `perf` | 0.2.1 | Bug fixes, Performance |
| `feat!` or a `BREAKING CHANGE:` footer | 0.3.0 before 1.0.0, then the next major | with a breaking-change note |
| `docs`, `ci`, `chore`, `test`, `build`, `refactor` | no release by themselves | hidden |

Choose the type that describes the change, never the version you want. To force a version, such as 1.0.0 for the
MVP, add `Release-As: 1.0.0` to the body of a commit merged to `main`.

Between releases the `pom.xml` files keep the last released version (`skip-snapshot`); the commit in
`/actuator/info` tells builds apart.

## The release app

release-please acts as the `feastround-release` GitHub App rather than with `GITHUB_TOKEN`, because GitHub runs no
workflows for pull requests opened with `GITHUB_TOKEN`: the required checks would never run and the release pull
request could never be merged. The app:

- may write contents, pull requests and issues (for the `autorelease` labels) in this repository only;
- gets a token that lasts one hour, created at the start of each run;
- has no bypass of the `main` or `release-tags` rulesets: its pull request passes CI and a person merges it.

Its client ID (`RELEASE_APP_CLIENT_ID`, a variable) and private key (`RELEASE_APP_PRIVATE_KEY`, a secret) live in
the `release` environment, which only `main` may use. To rotate the key, generate a new one on the app's page,
replace the secret, then delete the old key there.

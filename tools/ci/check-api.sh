#!/usr/bin/env bash
# Checks the OpenAPI specs in api/openapi.
#   1. Spectral: the style rules in api/.spectral.yaml; a warning fails too.
#   2. oasdiff, when a base is given: a breaking change against the same spec in the base fails,
#      unless the pull request title marks it as breaking (feat(api)!: ...).
# Usage: check-api.sh [base commit]    PR_TITLE is read from the environment when set.
set -euo pipefail
cd "$(git rev-parse --show-toplevel)"

shopt -s nullglob
specs=(api/openapi/*.yaml)
if [ ${#specs[@]} -eq 0 ]; then
  echo "No specs in api/openapi."
  exit 0
fi

echo "== Spectral: ${specs[*]}"
spectral lint --ruleset api/.spectral.yaml --fail-severity=warn --display-only-failures "${specs[@]}"

base="${1:-}"
[ -n "$base" ] || exit 0

# The base specs go to a temporary folder, so that their relative $refs still resolve.
old=$(mktemp -d)
trap 'rm -rf "$old"' EXIT
if git cat-file -e "$base:api/openapi" 2>/dev/null; then
  git archive "$base" api/openapi | tar -x -C "$old"
fi

breaking=false
for spec in "${specs[@]}"; do
  if [ ! -f "$old/$spec" ]; then
    echo "== oasdiff: $spec is new"
    continue
  fi
  echo "== oasdiff: $spec against $base"
  if ! oasdiff breaking --fail-on ERR --format text "$old/$spec" "$spec"; then
    breaking=true
  fi
done
for spec in "$old"/api/openapi/*.yaml; do
  if [ ! -f "${spec#"$old/"}" ]; then
    echo "== oasdiff: ${spec#"$old/"} was deleted"
    breaking=true
  fi
done

[ "$breaking" = true ] || exit 0
# Same marker as Conventional Commits: type(scope)!: summary
if [[ "${PR_TITLE:-}" =~ ^[a-z]+(\([a-z-]+\))?!: ]]; then
  echo "Breaking change accepted: the pull request title is marked with '!'."
  exit 0
fi
echo "Breaking API change. Make it backward compatible, or mark the pull request title with '!' and explain the migration."
exit 1

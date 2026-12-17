#!/usr/bin/env bash
# Checks a pull request title, passed in PR_TITLE, against Conventional Commits.
# Types and scopes are explained in docs/process/working-agreement.md.
set -euo pipefail

types="feat|fix|perf|refactor|test|docs|build|ci|chore|revert"
scopes="booking|payment|floor|restaurant|notification|gateway|search|analytics"
scopes="$scopes|platform|api|web|infra|deploy|ci|deps|deps-dev|docs|release"
pattern="^($types)(\(($scopes)\))?!?: [^[:space:]](.*[^.[:space:]])?$"

if [[ ! "${PR_TITLE:?}" =~ $pattern ]]; then
  echo "The title must look like: type(scope): summary"
  echo "  types:  ${types//|/, }"
  echo "  scopes: ${scopes//|/, } (optional)"
  echo "  no full stop at the end"
  exit 1
fi
echo "Title is valid."

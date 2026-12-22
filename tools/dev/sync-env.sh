#!/usr/bin/env bash
# Keeps .env in step with .env.example without touching what is already in .env:
#   - creates .env from the template when it does not exist;
#   - appends variables that the template gained since (with their harmless local defaults);
#   - lists variables whose value differs from the template, so a changed default is not missed.
# Usage: tools/dev/sync-env.sh   (make env runs it before every compose command)
set -euo pipefail
cd "$(git rev-parse --show-toplevel)"

if [ ! -f .env ]; then
  cp .env.example .env
  echo "Created .env from .env.example (local defaults only)."
  exit 0
fi

added=()
differs=()
while IFS= read -r line; do
  name=${line%%=*}
  current=$(grep -m1 "^$name=" .env || true)
  if [ -z "$current" ]; then
    printf '%s\n' "$line" >>.env
    added+=("$name")
  elif [ "$current" != "$line" ] && [[ "$name" != *PASSWORD* ]]; then
    differs+=("$name")
  fi
done < <(grep -E '^[A-Z][A-Z0-9_]*=' .env.example)

if [ ${#added[@]} -gt 0 ]; then
  echo "Added to .env from .env.example: ${added[*]}"
fi
if [ ${#differs[@]} -gt 0 ]; then
  echo "Kept your value, but .env.example now has another one: ${differs[*]}"
fi

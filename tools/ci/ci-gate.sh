#!/usr/bin/env bash
# Decides whether CI passed.
# Usage: ci-gate.sh <changes result> <job>:<needed>:<result>...
# A skipped job is fine only when it was not needed.
set -euo pipefail

echo "changes: $1"
[ "$1" = success ] || exit 1
shift
for job in "$@"; do
  IFS=: read -r name needed result <<<"$job"
  echo "$name: needed=$needed result=$result"
  case "$needed:$result" in
    true:success | false:skipped) ;;
    *) exit 1 ;;
  esac
done
echo "CI passed."

#!/usr/bin/env bash
# Checks the first line of a commit message file against Conventional Commits.
# Used by the commit-msg git hook (lefthook.yml). Usage: check-commit-msg.sh <file>
set -euo pipefail
# shellcheck source=tools/ci/conventional.sh
source "$(dirname "$0")/conventional.sh"

# First line that is not a comment.
subject=$(grep -v '^#' "${1:?}" | head -n 1 || true)

case "$subject" in
  # Written by git itself, or squashed away before merge.
  "Merge "* | "Revert \""* | "fixup! "* | "squash! "* | "amend! "*) exit 0 ;;
esac

if [[ ! "$subject" =~ $conventional_pattern ]]; then
  echo "The commit message must start with: type(scope): summary"
  conventional_help
  echo "Got: $subject"
  exit 1
fi

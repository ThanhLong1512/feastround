#!/usr/bin/env bash
# Checks a pull request title, passed in PR_TITLE, against Conventional Commits.
set -euo pipefail
# shellcheck source=tools/ci/conventional.sh
source "$(dirname "$0")/conventional.sh"

if [[ ! "${PR_TITLE:?}" =~ $conventional_pattern ]]; then
  echo "The title must look like: type(scope): summary"
  conventional_help
  exit 1
fi
echo "Title is valid."

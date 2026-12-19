#!/usr/bin/env bash
# Fails when a pull request description, passed in PR_BODY, is empty or still the template.
set -euo pipefail

body="${PR_BODY:-}"

if [ -z "${body//[[:space:]]/}" ]; then
  echo "The description is empty. Fill in the pull request template."
  exit 1
fi

# The template line "Closes #<issue>" left as it is. Mentioning the placeholder in text is fine.
if grep -qiE '(close[sd]?|fix(e[sd])?|resolve[sd]?|refs?):? +#<issue>' <<<"$body"; then
  echo 'The description still contains the placeholder "#<issue>": link the real issue or remove the line.'
  exit 1
fi

# Text under "## What", without HTML comments. Descriptions written by bots have no such heading.
if grep -q '^## What' <<<"$body"; then
  what=$(awk '/^## What/ { inside = 1; next } /^## / { inside = 0 } inside' <<<"$body" \
    | perl -0pe 's/<!--.*?-->//gs')
  if [ -z "${what//[[:space:]]/}" ]; then
    echo 'The "## What" section is empty. Say in one or two sentences what changes.'
    exit 1
  fi
fi

echo "Description is filled in."

#!/usr/bin/env bash
# Product changes must close an issue. Reads PR_TITLE and PR_BODY.
set -euo pipefail

if [[ ! "${PR_TITLE:?}" =~ ^(feat|fix|perf|refactor)[\(!:] ]]; then
  echo "This type of change does not need a linked issue."
  exit 0
fi
if grep -qiE '(^|[^[:alnum:]])(close[sd]?|fix(e[sd])?|resolve[sd]?):? +#[0-9]+' <<<"${PR_BODY:-}"; then
  echo "Linked issue found."
  exit 0
fi
echo 'feat, fix, perf and refactor need "Closes #<number>" in the description.'
exit 1

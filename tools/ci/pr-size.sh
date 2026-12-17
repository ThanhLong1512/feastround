#!/usr/bin/env bash
# Prints the pr-size label for the changes between two commits.
# Files marked generated or vendored in .gitattributes do not count.
# Usage: pr-size.sh <base> <head>
set -euo pipefail

total=0
while IFS=$'\t' read -r added deleted file; do
  # Binary files are listed as "-".
  [ "$added" = "-" ] && continue
  attributes=$(git check-attr linguist-generated linguist-vendored -- "$file")
  if grep -qE ': (set|true)$' <<<"$attributes"; then
    continue
  fi
  total=$((total + added + deleted))
done < <(git -c core.quotePath=false diff --numstat --no-renames "$1" "$2")

echo "Counted lines: $total" >&2
if [ "$total" -lt 50 ]; then echo "pr-size/xs"
elif [ "$total" -lt 150 ]; then echo "pr-size/s"
elif [ "$total" -lt 400 ]; then echo "pr-size/m"
elif [ "$total" -lt 800 ]; then echo "pr-size/l"
else echo "pr-size/xl"
fi

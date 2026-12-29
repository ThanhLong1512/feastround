#!/usr/bin/env bash
# Fails when a file in the last commit is stored with CRLF line endings although .gitattributes makes it text.
# Git stores text files with LF and converts on checkout (mvnw.cmd and *.bat get CRLF on disk), so a CRLF in the
# repository comes from a tool that bypassed that, such as a bot. Such a file shows as changed on every clone.
# Reads the commit through a temporary index: the real index and the working tree are never touched.
set -euo pipefail

index=$(mktemp)
trap 'rm -f "$index"' EXIT
GIT_INDEX_FILE=$index git read-tree "${1:-HEAD}"
wrong=$(GIT_INDEX_FILE=$index git -c core.quotePath=false ls-files --eol \
  | awk -F'\t' '$1 ~ /^i\/(crlf|mixed) .*attr\/text/ { print "  " $2 }')

if [ -n "$wrong" ]; then
  echo "These files are stored with CRLF line endings, which .gitattributes does not allow:"
  echo "$wrong"
  echo "Fix: git add --renormalize . && git commit"
  exit 1
fi
echo "Line endings follow .gitattributes."

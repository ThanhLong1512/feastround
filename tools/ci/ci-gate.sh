#!/usr/bin/env bash
# Decides whether CI passed. Reads CHANGES_RESULT, JAVA_NEEDED and JAVA_RESULT.
# A skipped Java job is fine only when no Java build was needed.
set -euo pipefail

echo "changes=$CHANGES_RESULT java-needed=$JAVA_NEEDED java=$JAVA_RESULT"
[ "$CHANGES_RESULT" = success ] || exit 1
case "$JAVA_NEEDED:$JAVA_RESULT" in
  true:success | false:skipped) echo "CI passed." ;;
  *) exit 1 ;;
esac

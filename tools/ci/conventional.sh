# Conventional Commits rules shared by the pull request title and commit message checks.
# Types and scopes are explained in docs/process/working-agreement.md.
# shellcheck shell=bash disable=SC2034 # sourced: the variables are used by the caller

types="feat|fix|perf|refactor|test|docs|build|ci|chore|revert"
scopes="booking|payment|floor|restaurant|notification|gateway|search|analytics"
scopes="$scopes|platform|api|web|infra|deploy|ci|deps|deps-dev|docs|release"
conventional_pattern="^($types)(\(($scopes)\))?!?: [^[:space:]](.*[^.[:space:]])?$"

conventional_help() {
  echo "  types:  ${types//|/, }"
  echo "  scopes: ${scopes//|/, } (optional)"
  echo "  no full stop at the end"
}

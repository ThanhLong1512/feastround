#!/usr/bin/env bash
# Reads changed file paths on stdin and prints what CI has to build:
#   java=true|false   whether the Java job runs
#   modules=a,b       affected Maven modules; empty means all of them
#   compose=true|false whether the local infrastructure is started and checked
#   api=true|false     whether the OpenAPI specs are linted and checked for breaking changes,
#                      and the TypeScript client is generated and type-checked
# A path that no rule knows leads to a full build, so nothing is skipped by accident.
set -euo pipefail
cd "$(git rev-parse --show-toplevel)"

full=false
compose=false
api=false
modules=""

# Prints the closest parent directory with a pom.xml, not counting the root.
module_of() {
  local dir
  dir=$(dirname "$1")
  while [ "$dir" != "." ]; do
    if [ -f "$dir/pom.xml" ]; then
      echo "$dir"
      return
    fi
    dir=$(dirname "$dir")
  done
}

while IFS= read -r file; do
  case "$file" in
    "") continue ;;
    # Every module depends on these, and Maven does not track BOM imports.
    # service-parent is inherited, not depended on, so -amd would not find the services.
    platform/platform-bom/* | platform/platform-parent/* | platform/service-parent/*) full=true; continue ;;
    # CI itself: prove that everything still works.
    .github/workflows/ci.yml | tools/ci/* | Makefile) full=true; compose=true; api=true; continue ;;
    # Tool versions: the Java build and the API checks use them.
    mise.toml | mise.lock) full=true; api=true; continue ;;
    # Shared API definitions: every service may build from them.
    api/openapi/common.yaml) full=true; api=true; continue ;;
    # A service's spec: its code is generated from it, so that service builds too.
    api/openapi/*.yaml)
      api=true
      spec=${file#api/openapi/}
      service="services/${spec%.yaml}-service"
      if [ -f "$service/pom.xml" ]; then modules="$modules$service"$'\n'; else full=true; fi
      continue ;;
    # API rules, and the TypeScript client generated from the specs.
    api/* | packages/* | package.json | pnpm-lock.yaml | pnpm-workspace.yaml) api=true; continue ;;
    # Local infrastructure and the Keycloak realm it imports.
    # token.sh is used by the smoke checks.
    deploy/local/* | deploy/keycloak/* | .env.example | tools/dev/token.sh) compose=true; continue ;;
    # No effect on the Java build.
    *.md | docs/* | .github/* | .vscode/* | tools/backlog/* | tools/dev/*) continue ;;
    LICENSE | .gitignore | .dockerignore) continue ;;
    # release-please reads these on main; a release pull request also changes every pom.xml, which builds everything.
    release-please-config.json | .release-please-manifest.json) continue ;;
  esac
  module=$(module_of "$file")
  if [ -z "$module" ]; then
    full=true
  else
    modules="$modules$module"$'\n'
  fi
done

if [ "$full" = true ]; then
  echo "java=true"
  echo "modules="
elif [ -n "$modules" ]; then
  echo "java=true"
  echo "modules=$(printf '%s' "$modules" | sort -u | paste -sd, -)"
else
  echo "java=false"
  echo "modules="
fi
echo "compose=$compose"
echo "api=$api"

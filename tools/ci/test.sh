#!/usr/bin/env bash
# Tests for the scripts in this directory. Run with: make test-ci
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
failed=0

check() { # name, expected, actual
  if [ "$2" = "$3" ]; then
    echo "ok    $1"
  else
    echo "FAIL  $1: expected [$2], got [$3]"
    failed=1
  fi
}
status() { if "$@" >/dev/null 2>&1; then echo pass; else echo fail; fi; }

# A small repository with two services.
repo=$(mktemp -d)
trap 'rm -rf "$repo"' EXIT
cd "$repo"
git init -q
mkdir -p platform/platform-bom services/a/src services/b services/a-service
touch pom.xml platform/platform-bom/pom.xml services/a/pom.xml services/b/pom.xml services/a-service/pom.xml
affected() { printf '%s\n' "$@" | "$here/affected-modules.sh" | paste -sd' ' -; }

check "docs only"            "java=false modules= compose=false api=false"                     "$(affected README.md docs/a/b.md docs/pic.png)"
check "no files"             "java=false modules= compose=false api=false"                     "$(affected "")"
check "one module"           "java=true modules=services/a compose=false api=false"            "$(affected services/a/src/X.java README.md)"
check "two modules"          "java=true modules=services/a,services/b compose=false api=false" "$(affected services/b/x services/a/src/X.java services/a/pom.xml)"
check "docs inside a module" "java=false modules= compose=false api=false"                     "$(affected services/a/README.md)"
check "root pom"             "java=true modules= compose=false api=false"                      "$(affected pom.xml services/a/pom.xml)"
check "platform BOM"         "java=true modules= compose=false api=false"                      "$(affected platform/platform-bom/pom.xml)"
check "service parent"       "java=true modules= compose=false api=false"                      "$(affected platform/service-parent/pom.xml)"
check "CI workflow"          "java=true modules= compose=true api=true"                      "$(affected .github/workflows/ci.yml)"
check "unknown path"         "java=true modules= compose=false api=false"                      "$(affected something/new.txt)"
check "local infra"          "java=false modules= compose=true api=false"        "$(affected deploy/local/docker-compose.yml docs/x.md)"
check "env template"         "java=false modules= compose=true api=false"        "$(affected .env.example)"
check "release config"       "java=false modules= compose=false api=false"                     "$(affected release-please-config.json .release-please-manifest.json CHANGELOG.md)"
check "Keycloak realm"       "java=false modules= compose=true api=false"        "$(affected deploy/keycloak/realm/10-feastround.yaml)"
check "token helper"         "java=false modules= compose=true api=false"        "$(affected tools/dev/token.sh)"
check "Makefile"             "java=true modules= compose=true api=true"         "$(affected Makefile)"
check "removed module"       "java=true modules= compose=false api=false"                      "$(affected services/gone/src/X.java)"
check "API ruleset"          "java=false modules= compose=false api=true"         "$(affected api/.spectral.yaml docs/x.md)"
check "API rule"             "java=false modules= compose=false api=true"         "$(affected api/functions/paginated.js)"
check "service spec"         "java=true modules=services/a-service compose=false api=true" "$(affected api/openapi/a.yaml)"
check "spec without service" "java=true modules= compose=false api=true"          "$(affected api/openapi/nothing.yaml)"
check "common definitions"   "java=true modules= compose=false api=true"          "$(affected api/openapi/common.yaml)"
check "TypeScript client"    "java=false modules= compose=false api=true"         "$(affected packages/api-client/src/fetcher.ts pnpm-lock.yaml)"
check "tool versions"        "java=true modules= compose=false api=true"          "$(affected mise.toml mise.lock)"

title() { PR_TITLE="$1" status "$here/check-pr-title.sh"; }
check "title with scope"     pass "$(title 'feat(booking): hold a table for ten minutes')"
check "title without scope"  pass "$(title 'build: scaffold maven monorepo')"
check "breaking title"       pass "$(title 'feat(api)!: drop v1')"
check "Dependabot title"     pass "$(title 'ci(deps): bump actions/checkout from 4 to 7 in the actions group')"
check "unknown type"         fail "$(title 'feature: add x')"
check "unknown scope"        fail "$(title 'feat(kitchen): add x')"
check "no summary"           fail "$(title 'feat: ')"
check "full stop"            fail "$(title 'feat: add x.')"
# shellcheck disable=SC2016 # the text must stay unexpanded
check "shell code in title"  fail "$(title '$(touch pwned)')"
check "nothing was executed" fail "$(status test -e pwned)"

msg() { printf '%s\n' "$@" > "$repo/msg.txt"; status "$here/check-commit-msg.sh" "$repo/msg.txt"; }
check "commit message"        pass "$(msg 'fix(booking): free the table' '' 'Body text.')"
check "comment lines skipped" pass "$(msg '# Please enter the message' 'docs: explain x')"
check "bad commit message"    fail "$(msg 'WIP')"
check "empty commit message"  fail "$(msg '')"
check "subject of 72 chars"   pass "$(msg "feat(booking): $(printf 'x%.0s' {1..57})")"
check "subject of 73 chars"   fail "$(msg "feat(booking): $(printf 'x%.0s' {1..58})")"
check "merge commit"          pass "$(msg "Merge branch 'main' into feat/1-x")"
check "fixup commit"          pass "$(msg 'fixup! feat: add x')"
check "git revert"            pass "$(msg 'Revert "feat: add x"')"

issue() { PR_TITLE="$1" PR_BODY="$2" status "$here/check-linked-issue.sh"; }
check "feat with issue"      pass "$(issue 'feat(web): x' 'Closes #12')"
check "feat without issue"   fail "$(issue 'feat(web): x' 'Refs #12')"
check "template placeholder" fail "$(issue 'fix: x' 'Closes #<issue>')"
check "docs without issue"   pass "$(issue 'docs: x' '')"

body() { PR_BODY="$1" status "$here/check-pr-body.sh"; }
template=$(cat "$here/../../.github/PULL_REQUEST_TEMPLATE/default.md")
check "description: template"     fail "$(body "$template")"
check "description: empty"        fail "$(body $'  \n ')"
check "description: placeholder"  fail "$(body $'## What\nAdds x.\n\n## Why\nCloses #<issue>')"
check "description: quotes it"   pass "$(body $'## What\nFails when the text still contains `#<issue>`.\n\n## Why\nCloses #3')"
check "description: Refs left"    fail "$(body $'## What\nAdds x.\n\n## Why\nRefs #<issue>')"
check "description: empty What"   fail "$(body $'## What\n<!-- One or two sentences -->\n\n## Why\nCloses #3')"
check "description: filled in"    pass "$(body $'## What\n<!-- One or two sentences -->\nAdds x.\n\n## Why\nCloses #3')"
check "description: Dependabot"   pass "$(body 'Bumps the actions group with 1 update.')"

gate() { status "$here/ci-gate.sh" "$@"; }
check "gate: build passed"       pass "$(gate success java:true:success compose:false:skipped)"
check "gate: docs only"          pass "$(gate success java:false:skipped compose:false:skipped)"
check "gate: infra only"         pass "$(gate success java:false:skipped compose:true:success)"
check "gate: build failed"       fail "$(gate success java:true:failure compose:false:skipped)"
check "gate: infra failed"       fail "$(gate success java:false:skipped compose:true:failure)"
check "gate: build cancelled"    fail "$(gate success java:true:cancelled)"
check "gate: wrongly skipped"    fail "$(gate success java:true:skipped)"
check "gate: detection failed"   fail "$(gate failure java::skipped)"
check "gate: API passed"         pass "$(gate success java:false:skipped compose:false:skipped api:true:success)"
check "gate: API failed"         fail "$(gate success java:false:skipped compose:false:skipped api:true:failure)"

commit() { git add -A && git -c user.name=t -c user.email=t@example.com -c commit.gpgsign=false commit -qm x; }
echo "*.lock linguist-generated=true" > .gitattributes
commit
seq 49 > code.txt; seq 5000 > big.lock
commit
check "size ignores generated" pr-size/xs "$("$here/pr-size.sh" HEAD^ HEAD 2>/dev/null)"
seq 100 900 > code.txt
commit
check "size of a large change" pr-size/xl "$("$here/pr-size.sh" HEAD^ HEAD 2>/dev/null)"

endings() { "$here/check-line-endings.sh" >/dev/null 2>&1 && echo pass || echo fail; }
printf '* text=auto eol=lf\n*.cmd text eol=crlf\n' > .gitattributes
printf 'a\r\nb\r\n' > tool.cmd
commit
check "line endings as asked"   pass "$(endings)"
# A bot that commits CRLF into the repository, past the conversion .gitattributes asks for.
blob=$(printf 'a\r\nb\r\n' | git hash-object -w --no-filters --stdin)
git update-index --cacheinfo "100644,$blob,tool.cmd"
git -c user.name=t -c user.email=t@example.com -c commit.gpgsign=false commit -qm crlf
check "CRLF stored in the repo" fail "$(endings)"
check "check leaves index alone" "$(git write-tree)" "$(endings >/dev/null; git write-tree)"

exit "$failed"

#!/usr/bin/env bash
# Tests the API rules: each case breaks api/testdata/valid.yaml in one way and expects
# exactly that rule to fire. Then checks that oasdiff catches a breaking change.
# Needs spectral and oasdiff (mise install). Run with: make api
# shellcheck disable=SC2016 # the cases are perl code: their $ must reach perl unexpanded
set -euo pipefail
root=$(cd "$(dirname "$0")/../.." && pwd)
failed=0

check() { # name, expected, actual
  if [ "$2" = "$3" ]; then
    echo "ok    $1"
  else
    echo "FAIL  $1: expected [$2], got [$3]"
    failed=1
  fi
}

# A copy of api/, so that the cases can change files and keep the relative $refs.
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
cp -R "$root/api" "$work/api"
valid="$root/api/testdata/valid.yaml"
case_file="$work/api/testdata/case.yaml"

# Rule codes that Spectral reports for a spec, sorted and on one line.
# Output that is not a JSON array means Spectral itself failed: that must not read as "no findings".
codes() {
  local out
  out=$(spectral lint --ruleset "$work/api/.spectral.yaml" --format json --quiet "$1" 2>/dev/null || true)
  if [ "${out:0:1}" != "[" ]; then
    echo "spectral did not run"
    return
  fi
  printf '%s\n' "$out" | grep -o '"code": *"[^"]*"' | sed 's/.*"\([^"]*\)"$/\1/' | sort -u | paste -sd' ' - || true
}
# Applies a perl substitution to a fresh copy of the valid spec and prints the rule codes.
broken() {
  perl -0pe "$1" "$valid" >"$case_file"
  if cmp -s "$valid" "$case_file"; then
    echo "substitution did not match: $1"
    return
  fi
  codes "$case_file"
}
has() { # expected code, actual codes
  case " $2 " in *" $1 "*) echo "$1" ;; *) echo "missing in: $2" ;; esac
}

check "common definitions"  "" "$(codes "$work/api/openapi/common.yaml")"
check "valid spec"          "" "$(codes "$work/api/testdata/valid.yaml")"

check "no version prefix"   fr-paths-versioned \
  "$(has fr-paths-versioned "$(broken 's{/api/v1/bookings:}{/bookings:}')")"
check "snake_case segment"  fr-paths-kebab-case \
  "$(has fr-paths-kebab-case "$(broken 's{/api/v1/bookings:}{/api/v1/my_bookings:}')")"
check "singular collection" fr-paths-plural-collections \
  "$(has fr-paths-plural-collections "$(broken 's{/api/v1/bookings/\{bookingId\}:}{/api/v1/booking/{bookingId}:}')")"
check "error as plain JSON" fr-errors-problem-json \
  "$(has fr-errors-problem-json "$(broken 's{\$ref: \x27\.\./openapi/common\.yaml#/components/responses/NotFound\x27}{description: Not found.\n          content:\n            application/json:\n              schema: {type: object}\n              example: {}}')")"
check "error without code"  fr-errors-problem-schema \
  "$(has fr-errors-problem-schema "$(broken 's{\$ref: \x27\.\./openapi/common\.yaml#/components/responses/NotFound\x27}{description: Not found.\n          content:\n            application/problem+json:\n              schema: {type: object, properties: {message: {type: string}}}\n              example: {message: gone}}')")"
check "bare array"          fr-lists-not-bare-arrays \
  "$(has fr-lists-not-bare-arrays "$(broken 's{\$ref: \x27#/components/schemas/BookingPage\x27}{type: array\n                items: {\$ref: \x27#/components/schemas/Booking\x27}}')")"
check "page without size"   fr-pages-take-page-and-size \
  "$(has fr-pages-take-page-and-size "$(broken 's{ *- \$ref: \x27\.\./openapi/common\.yaml#/components/parameters/Size\x27\n}{}')")"
check "body without example" fr-bodies-have-examples \
  "$(has fr-bodies-have-examples "$(broken 's{ *example: \{partySize: 6\}\n}{}')")"
check "money as float"      fr-money-is-not-float \
  "$(has fr-money-is-not-float "$(broken 's{(partySize: \{type: integer\}\n)}{$1        totalAmount: {type: number}\n}')")"
check "no operationId"      operation-operationId \
  "$(has operation-operationId "$(broken 's{ *operationId: getBooking\n}{}')")"

# Breaking changes, run through the same script as CI with a base commit.
repo="$work/repo"
mkdir -p "$repo/api/openapi"
cp "$work/api/.spectral.yaml" "$repo/api/"
cp -R "$work/api/functions" "$repo/api/"
cp "$work/api/openapi/common.yaml" "$repo/api/openapi/"
# The valid spec as a service spec: its refs to ../openapi/common.yaml become common.yaml.
sed 's#\.\./openapi/common\.yaml#common.yaml#' "$valid" >"$repo/api/openapi/booking.yaml"
git -C "$repo" init -q
commit() {
  git -C "$repo" add -A
  git -C "$repo" -c user.name=t -c user.email=t@example.com -c commit.gpgsign=false commit -qm "$1"
}
diff_status() { # PR title
  if (cd "$repo" && PR_TITLE="$1" "$root/tools/ci/check-api.sh" HEAD^ >/dev/null 2>&1); then echo pass; else echo fail; fi
}
commit base
perl -0pi -e 's{(required: \[partySize\]\n      properties:\n        partySize: \{type: integer, minimum: 1, maximum: 50\}\n)}{$1        note: {type: string, maxLength: 200}\n}' "$repo/api/openapi/booking.yaml"
commit "optional field"
check "optional request field" pass "$(diff_status 'feat(booking): add a note')"
perl -0pi -e 's{required: \[id, partySize\]}{required: [id]}; s{        partySize: \{type: integer\}\n}{}' "$repo/api/openapi/booking.yaml"
commit "removed field"
check "removed response field" fail "$(diff_status 'feat(booking): drop party size')"
check "marked as breaking"     pass "$(diff_status 'feat(booking)!: drop party size')"
git -C "$repo" rm -q api/openapi/booking.yaml
commit "deleted spec"
check "deleted spec"           fail "$(diff_status 'chore: tidy up')"

exit "$failed"

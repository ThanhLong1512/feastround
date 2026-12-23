#!/usr/bin/env bash
# Prints an access token of a demo user from the local Keycloak (client dev-cli, local only).
# Usage: tools/dev/token.sh <user> [--claims]
#   user      diner | host.q1 | manager | admin  (the part before @demo.local)
#   --claims  print the decoded payload instead of the token
# Reads .env (or ENV_FILE). Needs the full profile: make up PROFILES=full
set -euo pipefail
cd "$(git rev-parse --show-toplevel)"
set -a
# shellcheck source=/dev/null
source "${ENV_FILE:-.env}"
set +a

user=${1:?"Usage: $0 <diner|host.q1|manager|admin> [--claims]"}
response=$(curl -sS --fail-with-body \
  -d client_id=dev-cli -d grant_type=password -d scope=openid \
  --data-urlencode "username=$user@demo.local" \
  --data-urlencode "password=$DEMO_USER_PASSWORD" \
  "http://127.0.0.1:$KEYCLOAK_PORT/realms/feastround/protocol/openid-connect/token") || {
  echo "No token for $user@demo.local: $response" >&2
  exit 1
}
token=$(python3 -I -c 'import json, sys; print(json.load(sys.stdin)["access_token"])' <<<"$response")

if [ "${2:-}" = "--claims" ]; then
  python3 -I -c '
import base64, json, sys
payload = sys.argv[1].split(".")[1]
payload += "=" * (-len(payload) % 4)
print(json.dumps(json.loads(base64.urlsafe_b64decode(payload)), indent=2, sort_keys=True))
' "$token"
else
  echo "$token"
fi

#!/usr/bin/env bash
# Checks that the running local infrastructure works, not only that it started.
# Usage: deploy/local/smoke.sh   (after make up; reads .env)
set -euo pipefail
cd "$(git rev-parse --show-toplevel)"
set -a
# shellcheck source=/dev/null
source .env
set +a
compose=(docker compose --env-file .env -f deploy/local/docker-compose.yml)
failed=0

check() { # name, command...
  local name=$1
  shift
  if "$@" >/dev/null 2>&1; then echo "ok    $name"; else echo "FAIL  $name"; failed=1; fi
}
sql() { # user, password, database, query
  "${compose[@]}" exec -T -e PGPASSWORD="$2" postgres \
    psql -h 127.0.0.1 -U "$1" -d "$3" -v ON_ERROR_STOP=1 -tAc "$4"
}
# shellcheck disable=SC2329 # both are called through check
is() { [ "$1" = "$2" ]; }
# shellcheck disable=SC2329
fails() { ! "$@"; }

for svc in ${SERVICES//,/ }; do
  upper=$(tr '[:lower:]' '[:upper:]' <<<"$svc")
  migrator_password_var="${upper}_DB_MIGRATOR_PASSWORD"
  app_password_var="${upper}_DB_APP_PASSWORD"
  migrator_password=${!migrator_password_var}
  app_password=${!app_password_var}

  check "$svc: migrator owns the schema" is "$(sql "${svc}_migrator" "$migrator_password" "$svc" \
    "select nspowner::regrole from pg_namespace where nspname = '$svc'")" "${svc}_migrator"
  check "$svc: migrator can create tables" sql "${svc}_migrator" "$migrator_password" "$svc" \
    "create table smoke_check (id int); insert into smoke_check values (1)"
  check "$svc: app can read and write rows" sql "${svc}_app" "$app_password" "$svc" \
    "insert into smoke_check values (2); select count(*) from smoke_check"
  check "$svc: app cannot create tables" fails sql "${svc}_app" "$app_password" "$svc" \
    "create table not_allowed (id int)"
  check "$svc: app does not bypass RLS" is "$(sql "${svc}_app" "$app_password" "$svc" \
    "select rolbypassrls from pg_roles where rolname = current_user")" "f"
  check "$svc: app cannot open another database" fails sql "${svc}_app" "$app_password" postgres "select 1"
  sql "${svc}_migrator" "$migrator_password" "$svc" "drop table smoke_check" >/dev/null
done

check "kafka: broker answers" "${compose[@]}" exec -T kafka nc -z localhost 29092
check "valkey: write and read" is "$("${compose[@]}" exec -T valkey sh -c \
  'valkey-cli set smoke ok >/dev/null && valkey-cli get smoke && valkey-cli del smoke >/dev/null')" "ok"

subject="smoke-$(date +%s)"
printf 'Subject: %s\r\n\r\nhello\r\n' "$subject" >/tmp/feastround-smoke-mail.txt
check "mailpit: accepts mail" curl -sf --url "smtp://127.0.0.1:$MAILPIT_SMTP_PORT" \
  --mail-from smoke@example.test --mail-rcpt guest@example.test --upload-file /tmp/feastround-smoke-mail.txt
check "mailpit: shows the mail" bash -c "curl -sf 'http://127.0.0.1:$MAILPIT_UI_PORT/api/v1/search?query=subject:$subject' | grep -q '\"messages_count\":1'"
rm -f /tmp/feastround-smoke-mail.txt

running=$("${compose[@]}" ps --services --status running)
if grep -qx keycloak <<<"$running"; then
  check "keycloak: feastround realm" curl -sf "http://127.0.0.1:$KEYCLOAK_PORT/realms/feastround/.well-known/openid-configuration"
  # What services will rely on: roles, tenant claims only for staff, and the gateway audience.
  claims() { tools/dev/token.sh "$1" --claims | python3 -I -c "$2"; }
  has() { # user, python expression over the claims dict c
    claims "$1" "import json, sys; c = json.load(sys.stdin); sys.exit(0 if ($2) else 1)"
  }
  tenant='"01940000-0000-7000-8000-000000000001"'
  check "keycloak: diner is a diner without a tenant" has diner \
    "'diner' in c['realm_access']['roles'] and 'tenant_id' not in c and 'gateway' in c['aud']"
  check "keycloak: host has tenant and restaurant" has host.q1 \
    "'host' in c['realm_access']['roles'] and c.get('tenant_id') == $tenant and c.get('restaurant_id') == '01940000-0000-7000-8000-000000000101'"
  check "keycloak: manager has a tenant, no restaurant" has manager \
    "'manager' in c['realm_access']['roles'] and c.get('tenant_id') == $tenant and 'restaurant_id' not in c"
  check "keycloak: admin is not in a tenant" has admin \
    "'platform-admin' in c['realm_access']['roles'] and 'tenant_id' not in c"
  check "keycloak: tokens live 5 minutes" has diner "c['exp'] - c['iat'] == 300"
  check "keycloak: a diner cannot set its own tenant" bash -c "
    token=\$(tools/dev/token.sh diner)
    code=\$(curl -s -o /dev/null -w '%{http_code}' -X POST -H \"Authorization: Bearer \$token\" \\
      -H 'Content-Type: application/json' 'http://127.0.0.1:$KEYCLOAK_PORT/realms/feastround/account' \\
      -d '{\"username\":\"diner@demo.local\",\"email\":\"diner@demo.local\",\"attributes\":{\"tenant_id\":[$tenant]}}')
    [ \"\$code\" = 400 ]"
fi

exit "$failed"

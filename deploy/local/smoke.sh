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
  check "keycloak: realm endpoint" curl -sf "http://127.0.0.1:$KEYCLOAK_PORT/realms/master/.well-known/openid-configuration"
fi

exit "$failed"

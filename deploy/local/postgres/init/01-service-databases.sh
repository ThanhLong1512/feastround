#!/usr/bin/env bash
# Runs once, when the Postgres volume is empty. For every service in SERVICES it creates:
#   <svc>_migrator  owns the database and the schema; Flyway runs as this role
#   <svc>_app       the running service: reads and writes rows only, never BYPASSRLS
# Passwords come from <SVC>_DB_MIGRATOR_PASSWORD and <SVC>_DB_APP_PASSWORD.
set -euo pipefail

# Service roles may connect only to their own database.
psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname postgres <<'SQL'
REVOKE CONNECT ON DATABASE postgres FROM PUBLIC;
SQL

for svc in ${SERVICES//,/ }; do
  upper=$(tr '[:lower:]' '[:upper:]' <<<"$svc")
  migrator_password_var="${upper}_DB_MIGRATOR_PASSWORD"
  app_password_var="${upper}_DB_APP_PASSWORD"
  echo "Creating database and roles for $svc"

  psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname postgres \
    -v svc="$svc" \
    -v migrator="${svc}_migrator" -v migrator_password="${!migrator_password_var:?}" \
    -v app="${svc}_app" -v app_password="${!app_password_var:?}" <<'SQL'
CREATE ROLE :"migrator" LOGIN PASSWORD :'migrator_password' NOSUPERUSER NOCREATEDB NOCREATEROLE NOBYPASSRLS;
CREATE ROLE :"app" LOGIN PASSWORD :'app_password' NOSUPERUSER NOCREATEDB NOCREATEROLE NOBYPASSRLS;
CREATE DATABASE :"svc" OWNER :"migrator";
REVOKE ALL ON DATABASE :"svc" FROM PUBLIC;
GRANT CONNECT ON DATABASE :"svc" TO :"app";
SQL

  psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname "$svc" \
    -v svc="$svc" -v migrator="${svc}_migrator" -v app="${svc}_app" <<'SQL'
REVOKE ALL ON SCHEMA public FROM PUBLIC;
CREATE SCHEMA :"svc" AUTHORIZATION :"migrator";
GRANT USAGE ON SCHEMA :"svc" TO :"app";
ALTER ROLE :"app" SET search_path = :"svc";
ALTER ROLE :"migrator" SET search_path = :"svc";
-- Tables and sequences that Flyway creates later are usable by the app role, nothing more.
ALTER DEFAULT PRIVILEGES FOR ROLE :"migrator" IN SCHEMA :"svc"
  GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO :"app";
ALTER DEFAULT PRIVILEGES FOR ROLE :"migrator" IN SCHEMA :"svc"
  GRANT USAGE, SELECT ON SEQUENCES TO :"app";
SQL
done

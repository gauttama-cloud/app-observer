#!/usr/bin/env bash
# Создаёт read-only роль results_ro на уже развёрнутом Postgres (сервер приёма).
# Не трогает Ktor/Caddy/Grafana. Секреты только из env.
#
# Использование (из tools/results-ui или с путём к compose):
#   RESULTS_PG_PASSWORD=... POSTGRES_USER=app_observer POSTGRES_DB=app_observer \
#     COMPOSE_FILE=../../server/docker-compose.prod.yml ./scripts/setup-results-ro.sh
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
: "${RESULTS_PG_PASSWORD:?set RESULTS_PG_PASSWORD}"
: "${POSTGRES_USER:=app_observer}"
: "${POSTGRES_DB:=app_observer}"
COMPOSE_FILE="${COMPOSE_FILE:-}"

if [[ -n "$COMPOSE_FILE" ]]; then
  COMPOSE=(docker compose -f "$COMPOSE_FILE" --env-file "$(dirname "$COMPOSE_FILE")/.env")
  "${COMPOSE[@]}" cp "$ROOT_DIR/sql/readonly-role.sql" postgres:/tmp/results-readonly.sql
  ESCAPED="${RESULTS_PG_PASSWORD//\'/\'\'}"
  "${COMPOSE[@]}" exec -T postgres \
    psql -v ON_ERROR_STOP=1 -q -U "$POSTGRES_USER" -d "$POSTGRES_DB" <<SQL
\set QUIET on
SELECT set_config('app.results_pg_password', '${ESCAPED}', false);
\set QUIET off
\i /tmp/results-readonly.sql
SQL
else
  : "${DATABASE_ADMIN_URL:?set DATABASE_ADMIN_URL or COMPOSE_FILE}"
  node --import tsx "$ROOT_DIR/scripts/db-reset.ts"
fi

echo "results_ro ready"

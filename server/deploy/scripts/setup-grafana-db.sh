#!/usr/bin/env bash
# Создаёт read-only роль grafana_ro и (опционально) демо-данные.
# Запускать из server/ с заполненным .env:
#   ./deploy/scripts/setup-grafana-db.sh
#   SEED_DEMO=1 ./deploy/scripts/setup-grafana-db.sh
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "$0")/../.." && pwd)"
cd "$ROOT_DIR"

if [[ ! -f .env ]]; then
  echo "missing .env in $ROOT_DIR" >&2
  exit 1
fi

set -a
# shellcheck disable=SC1091
source .env
set +a

: "${GRAFANA_PG_PASSWORD:?set GRAFANA_PG_PASSWORD in .env}"
: "${POSTGRES_USER:=app_observer}"
: "${POSTGRES_DB:=app_observer}"

COMPOSE=(docker compose -f docker-compose.prod.yml --env-file .env)

"${COMPOSE[@]}" cp deploy/sql/grafana-readonly.sql postgres:/tmp/grafana-readonly.sql

# Передаём пароль через set_config (без echo в логи compose).
ESCAPED="${GRAFANA_PG_PASSWORD//\'/\'\'}"
"${COMPOSE[@]}" exec -T postgres \
  psql -v ON_ERROR_STOP=1 -q -U "$POSTGRES_USER" -d "$POSTGRES_DB" <<SQL
\set QUIET on
SELECT set_config('app.grafana_pg_password', '${ESCAPED}', false);
\set QUIET off
\i /tmp/grafana-readonly.sql
SQL

if [[ "${SEED_DEMO:-0}" == "1" ]]; then
  "${COMPOSE[@]}" cp deploy/sql/grafana-demo-seed.sql postgres:/tmp/grafana-demo-seed.sql
  "${COMPOSE[@]}" exec -T postgres \
    psql -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB" \
    -f /tmp/grafana-demo-seed.sql
  echo "demo seed applied (demo-grafana-*)"
fi

echo "grafana_ro ready"

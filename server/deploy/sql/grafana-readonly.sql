-- Read-only роль для Grafana (пароль задаётся деплой-скриптом через format/%L).
-- Секреты в git не коммитятся.

DO $$
BEGIN
  IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'grafana_ro') THEN
    EXECUTE format('CREATE ROLE grafana_ro LOGIN PASSWORD %L', current_setting('app.grafana_pg_password'));
  ELSE
    EXECUTE format('ALTER ROLE grafana_ro WITH LOGIN PASSWORD %L', current_setting('app.grafana_pg_password'));
  END IF;
END
$$;

GRANT CONNECT ON DATABASE app_observer TO grafana_ro;
GRANT USAGE ON SCHEMA public TO grafana_ro;
GRANT SELECT ON ALL TABLES IN SCHEMA public TO grafana_ro;
GRANT SELECT ON ALL SEQUENCES IN SCHEMA public TO grafana_ro;
ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT SELECT ON TABLES TO grafana_ro;
ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT SELECT ON SEQUENCES TO grafana_ro;

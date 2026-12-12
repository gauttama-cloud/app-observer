-- Read-only роль для Results UI (пароль задаётся через set_config app.results_pg_password).
-- Аналог grafana_ro; секреты в git не коммитятся.

DO $$
BEGIN
  IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'results_ro') THEN
    EXECUTE format('CREATE ROLE results_ro LOGIN PASSWORD %L', current_setting('app.results_pg_password'));
  ELSE
    EXECUTE format('ALTER ROLE results_ro WITH LOGIN PASSWORD %L', current_setting('app.results_pg_password'));
  END IF;
END
$$;

GRANT CONNECT ON DATABASE app_observer TO results_ro;
GRANT USAGE ON SCHEMA public TO results_ro;
GRANT SELECT ON ALL TABLES IN SCHEMA public TO results_ro;
GRANT SELECT ON ALL SEQUENCES IN SCHEMA public TO results_ro;
ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT SELECT ON TABLES TO results_ro;
ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT SELECT ON SEQUENCES TO results_ro;

-- Запрет записи явно (на случай будущих grants)
REVOKE INSERT, UPDATE, DELETE, TRUNCATE ON ALL TABLES IN SCHEMA public FROM results_ro;

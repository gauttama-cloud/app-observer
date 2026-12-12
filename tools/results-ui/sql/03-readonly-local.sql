-- Локальный docker-compose: роль results_ro с известным паролем (только для стенда).
DO $$
BEGIN
  IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'results_ro') THEN
    CREATE ROLE results_ro LOGIN PASSWORD 'results_ro_local';
  ELSE
    ALTER ROLE results_ro WITH LOGIN PASSWORD 'results_ro_local';
  END IF;
END
$$;

GRANT CONNECT ON DATABASE app_observer TO results_ro;
GRANT USAGE ON SCHEMA public TO results_ro;
GRANT SELECT ON ALL TABLES IN SCHEMA public TO results_ro;
GRANT SELECT ON ALL SEQUENCES IN SCHEMA public TO results_ro;
ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT SELECT ON TABLES TO results_ro;
ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT SELECT ON SEQUENCES TO results_ro;
REVOKE INSERT, UPDATE, DELETE, TRUNCATE ON ALL TABLES IN SCHEMA public FROM results_ro;

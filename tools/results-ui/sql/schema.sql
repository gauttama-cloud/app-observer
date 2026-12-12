-- Схема sessions/events как на сервере приёма (Exposed / Grafana).
-- Для локальных тестов и docker-compose; на проде таблицы уже есть.

CREATE TABLE IF NOT EXISTS sessions (
    id                  VARCHAR(64) PRIMARY KEY,
    target_package      VARCHAR(255),
    started_at_ms       BIGINT NOT NULL,
    ended_at_ms         BIGINT,
    status              VARCHAR(32) NOT NULL,
    device_token        VARCHAR(64),
    ai_analysis_opt_in  BOOLEAN NOT NULL DEFAULT FALSE
);

CREATE TABLE IF NOT EXISTS events (
    id                   VARCHAR(64) PRIMARY KEY,
    session_id           VARCHAR(64) NOT NULL REFERENCES sessions(id),
    timestamp_ms         BIGINT NOT NULL,
    source               VARCHAR(32) NOT NULL,
    type                 VARCHAR(128) NOT NULL,
    payload_json         TEXT NOT NULL,
    elapsed_realtime_nanos BIGINT NOT NULL DEFAULT 0,
    seq                  BIGINT NOT NULL DEFAULT 0,
    operator_action_id   VARCHAR(128)
);

CREATE INDEX IF NOT EXISTS idx_events_session ON events(session_id);
CREATE INDEX IF NOT EXISTS idx_events_ts ON events(timestamp_ms);
CREATE INDEX IF NOT EXISTS idx_events_session_seq ON events(session_id, seq);

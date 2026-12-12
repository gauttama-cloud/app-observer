-- ОПЦИОНАЛЬНАЯ миграция: замаскированные кадры экрана.
-- НЕ применяется на проде этим PR (sessions/events/Grafana не трогаем).
-- Включить локально / после явного разрешения Ilia:
--   ENABLE_SESSION_FRAMES=true (Exposed createMissing) ИЛИ
--   psql "$DATABASE_URL" -f server/src/main/resources/db/optional/session_frames.sql
--
-- Хранение: метаданные в БД, байты — файл под FRAME_STORAGE_DIR (или inline_bytes для демо).
-- Retention (рекомендация): 7 суток; чистильщик отдельным cron (не в этом PR).

CREATE TABLE IF NOT EXISTS session_frames (
    id              VARCHAR(64) PRIMARY KEY,
    session_id      VARCHAR(64) NOT NULL REFERENCES sessions(id),
    timestamp_ms    BIGINT NOT NULL,
    seq             BIGINT NOT NULL DEFAULT 0,
    width           INT NOT NULL,
    height          INT NOT NULL,
    mime            VARCHAR(64) NOT NULL DEFAULT 'image/jpeg',
    masked          BOOLEAN NOT NULL,
    pixelate_block  INT NOT NULL DEFAULT 8,
    package_name    VARCHAR(255),
    screen_class    VARCHAR(255),
    storage_path    TEXT,
    inline_bytes    BYTEA,
    created_at_ms   BIGINT NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_session_frames_session_ts
    ON session_frames (session_id, timestamp_ms);

CREATE INDEX IF NOT EXISTS idx_session_frames_session_seq
    ON session_frames (session_id, seq);

-- Кадры без masked=true не должны попадать в таблицу (проверка на уровне API).

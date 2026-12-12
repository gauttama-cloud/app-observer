-- ОПЦИОНАЛЬНО: таблица замаскированных кадров (не трогает sessions/events).
-- Локально применяется db:reset. На прод Beget этим PR НЕ накатываем.
-- Совпадает с server/src/main/resources/db/optional/session_frames.sql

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

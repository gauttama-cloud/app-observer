package ru.gauttama.appobserver.server.db

import org.jetbrains.exposed.sql.Table

/**
 * Отдельная таблица кадров — не часть обязательной схемы sessions/events.
 * Создаётся только при ENABLE_SESSION_FRAMES=true / testing+flag.
 * SQL: resources/db/optional/session_frames.sql
 */
object SessionFramesTable : Table("session_frames") {
    val id = varchar("id", 64)
    val sessionId = varchar("session_id", 64).references(SessionsTable.id)
    val timestampMs = long("timestamp_ms")
    val seq = long("seq").default(0L)
    val width = integer("width")
    val height = integer("height")
    val mime = varchar("mime", 64).default("image/jpeg")
    val masked = bool("masked")
    val pixelateBlock = integer("pixelate_block").default(8)
    val packageName = varchar("package_name", 255).nullable()
    val screenClass = varchar("screen_class", 255).nullable()
    val storagePath = text("storage_path").nullable()
    val inlineBytes = binary("inline_bytes").nullable()
    val createdAtMs = long("created_at_ms")

    override val primaryKey = PrimaryKey(id)

    init {
        index(false, sessionId, timestampMs)
        index(false, sessionId, seq)
    }
}

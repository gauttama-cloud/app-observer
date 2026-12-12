package ru.gauttama.appobserver.server.distribution.db

import org.jetbrains.exposed.sql.Table

/**
 * Только новые таблицы раздачи APK (не меняет sessions/events).
 * Изолировано для переноса на Spring.
 */
object ApkVersionsTable : Table("apk_versions") {
    val id = varchar("id", 64)
    val versionCode = integer("version_code")
    val versionName = varchar("version_name", 64)
    val sha256 = varchar("sha256", 64)
    val fileName = varchar("file_name", 255)
    val storageKey = varchar("storage_key", 255)
    val sizeBytes = long("size_bytes")
    val releaseNotes = text("release_notes").nullable()
    val publishedAtMs = long("published_at_ms")
    val isLatest = bool("is_latest").default(false)

    override val primaryKey = PrimaryKey(id)

    init {
        uniqueIndex(versionCode)
        index(false, isLatest)
    }
}

object EmployeesTable : Table("employees") {
    val id = varchar("id", 64)
    /** Нормализованный email (lower/trim). В API/логах только маска. */
    val email = varchar("email", 320)
    val inviteToken = varchar("invite_token", 64)
    val createdAtMs = long("created_at_ms")
    val lastInviteSentAtMs = long("last_invite_sent_at_ms").nullable()
    val active = bool("active").default(true)
    /** Chat id мессенджера (Telegram и т.п.). В логах — маска. */
    val messengerChatId = varchar("messenger_chat_id", 128).nullable()

    override val primaryKey = PrimaryKey(id)

    init {
        uniqueIndex(email)
        uniqueIndex(inviteToken)
        index(false, messengerChatId)
    }
}

package ru.gauttama.appobserver.server.db

import org.jetbrains.exposed.sql.Table

/**
 * Единый конфиг тоглов наблюдателя (AO-26).
 * Ключ — device_token (или `_default` для общего).
 */
object ObserverTogglesTable : Table("observer_toggles") {
    val deviceToken = varchar("device_token", 128)
    val maskingEnabled = bool("masking_enabled").default(true)
    val aiAnalysisOptIn = bool("ai_analysis_opt_in").default(false)
    val voiceOptIn = bool("voice_opt_in").default(false)
    val voiceFrustrationOptIn = bool("voice_frustration_opt_in").default(false)
    val screenCaptureOptIn = bool("screen_capture_opt_in").default(false)
    val updatedAtMs = long("updated_at_ms")
    /** phone | web — имя свойства не `source` (конфликт с Exposed ColumnSet). */
    val changeSource = varchar("change_source", 16)
    override val primaryKey = PrimaryKey(deviceToken)
}

object ObserverToggleAuditTable : Table("observer_toggle_audit") {
    val id = long("id").autoIncrement()
    val deviceToken = varchar("device_token", 128)
    val changedAtMs = long("changed_at_ms")
    val changeSource = varchar("change_source", 16)
    val payloadJson = text("payload_json")
    override val primaryKey = PrimaryKey(id)
}

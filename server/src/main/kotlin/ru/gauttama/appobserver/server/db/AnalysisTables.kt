package ru.gauttama.appobserver.server.db

import org.jetbrains.exposed.sql.Table

/**
 * Результаты ИИ-анализа (сессия или отчёт по пакету за период).
 */
object AnalysisResultsTable : Table("analysis_results") {
    val id = varchar("id", 64)
    val kind = varchar("kind", 32) // SESSION | PACKAGE_REPORT
    val sessionId = varchar("session_id", 64).nullable()
    val targetPackage = varchar("target_package", 255).nullable()
    val fromMs = long("from_ms").nullable()
    val toMs = long("to_ms").nullable()
    val inputHash = varchar("input_hash", 64)
    val statsJson = text("stats_json")
    val resultJson = text("result_json")
    val provider = varchar("provider", 64)
    val promptTokens = integer("prompt_tokens")
    val completionTokens = integer("completion_tokens")
    val createdAtMs = long("created_at_ms")
    val status = varchar("status", 32) // OK | BLOCKED_PII | DISABLED | BUDGET | ERROR

    override val primaryKey = PrimaryKey(id)

    init {
        index(false, sessionId)
        index(false, targetPackage)
        index(false, inputHash)
        index(false, createdAtMs)
    }
}

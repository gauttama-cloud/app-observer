package ru.gauttama.appobserver.server.db

import org.jetbrains.exposed.sql.Table

/**
 * Миграция схемы (каркас): Exposed SchemaUtils.createMissingTablesAndColumns.
 * На следующих этапах — Flyway/Liquibase с версионированными SQL.
 */
object SessionsTable : Table("sessions") {
    val id = varchar("id", 64)
    val targetPackage = varchar("target_package", 255).nullable()
    val startedAtMs = long("started_at_ms")
    val endedAtMs = long("ended_at_ms").nullable()
    val status = varchar("status", 32)
    val deviceToken = varchar("device_token", 64).nullable()
    /** Opt-in пользователя на ИИ-анализ (с экрана согласия Android). По умолчанию выкл. */
    val aiAnalysisOptIn = bool("ai_analysis_opt_in").default(false)

    override val primaryKey = PrimaryKey(id)
}

object EventsTable : Table("events") {
    val id = varchar("id", 64)
    val sessionId = varchar("session_id", 64).references(SessionsTable.id)
    val timestampMs = long("timestamp_ms")
    val eventSource = varchar("source", 32)
    val type = varchar("type", 128)
    val payloadJson = text("payload_json")

    override val primaryKey = PrimaryKey(id)

    init {
        index(false, sessionId)
        index(false, timestampMs)
    }
}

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
    /** Монотонные наносекунды с устройства (elapsedRealtimeNanos). */
    val elapsedRealtimeNanos = long("elapsed_realtime_nanos").default(0L)
    /** Порядковый номер в сессии. */
    val seq = long("seq").default(0L)
    /** Корреляционный id действия OperatorBot. */
    val operatorActionId = varchar("operator_action_id", 128).nullable()

    override val primaryKey = PrimaryKey(id)

    init {
        index(false, sessionId)
        index(false, timestampMs)
        index(false, sessionId, seq)
        index(false, elapsedRealtimeNanos)
    }
}

/** Итоги прогонов универсального тестировщика (AO-15). */
object TestRunsTable : Table("test_runs") {
    val id = varchar("id", 64)
    val scenarioId = varchar("scenario_id", 128)
    val scenarioName = varchar("scenario_name", 255)
    val targetPackage = varchar("target_package", 255)
    val observerSessionId = varchar("observer_session_id", 64).nullable()
    val startedAtMs = long("started_at_ms")
    val endedAtMs = long("ended_at_ms")
    val status = varchar("status", 32)
    val observerEventCount = integer("observer_event_count").default(0)
    val payloadsMasked = bool("payloads_masked").default(true)
    val deviceHint = varchar("device_hint", 64).nullable()
    val stopReason = text("stop_reason").nullable()
    /** Полный JSON отчёта (уже без сырых ПДн). */
    val reportJson = text("report_json")
    val receivedAtMs = long("received_at_ms")

    override val primaryKey = PrimaryKey(id)

    init {
        index(false, scenarioId)
        index(false, startedAtMs)
        index(false, observerSessionId)
    }
}

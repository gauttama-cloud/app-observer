package ru.gauttama.appobserver.server.db

import org.jetbrains.exposed.sql.SortOrder
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.batchInsert
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.transactions.transaction
import ru.gauttama.appobserver.server.models.EventDto
import ru.gauttama.appobserver.server.models.EventsAcceptedDto
import ru.gauttama.appobserver.server.models.SessionDetailDto
import ru.gauttama.appobserver.server.models.SessionDto

object SessionRepository {

    fun createSession(session: SessionDto): SessionDto = transaction {
        val existing = SessionsTable.selectAll()
            .where { SessionsTable.id eq session.id }
            .singleOrNull()
        if (existing != null) {
            return@transaction session
        }
        SessionsTable.insert {
            it[id] = session.id
            it[targetPackage] = session.targetPackage
            it[startedAtMs] = session.startedAtMs
            it[endedAtMs] = session.endedAtMs
            it[status] = session.status
            it[deviceToken] = session.deviceToken
            it[aiAnalysisOptIn] = session.aiAnalysisOptIn
        }
        session
    }

    fun listSessions(): List<SessionDto> = transaction {
        SessionsTable.selectAll()
            .orderBy(SessionsTable.startedAtMs, SortOrder.DESC)
            .map { row ->
                SessionDto(
                    id = row[SessionsTable.id],
                    targetPackage = row[SessionsTable.targetPackage],
                    startedAtMs = row[SessionsTable.startedAtMs],
                    endedAtMs = row[SessionsTable.endedAtMs],
                    status = row[SessionsTable.status],
                    deviceToken = row[SessionsTable.deviceToken],
                    aiAnalysisOptIn = row[SessionsTable.aiAnalysisOptIn],
                )
            }
    }

    fun getSession(id: String): SessionDetailDto = transaction {
        val sessionRow = SessionsTable.selectAll()
            .where { SessionsTable.id eq id }
            .singleOrNull()
            ?: throw NoSuchElementException("Сессия не найдена: $id")

        val session = SessionDto(
            id = sessionRow[SessionsTable.id],
            targetPackage = sessionRow[SessionsTable.targetPackage],
            startedAtMs = sessionRow[SessionsTable.startedAtMs],
            endedAtMs = sessionRow[SessionsTable.endedAtMs],
            status = sessionRow[SessionsTable.status],
            deviceToken = sessionRow[SessionsTable.deviceToken],
            aiAnalysisOptIn = sessionRow[SessionsTable.aiAnalysisOptIn],
        )
        val events = EventsTable.selectAll()
            .where { EventsTable.sessionId eq id }
            .orderBy(EventsTable.seq to SortOrder.ASC, EventsTable.elapsedRealtimeNanos to SortOrder.ASC, EventsTable.timestampMs to SortOrder.ASC)
            .map { row ->
                EventDto(
                    id = row[EventsTable.id],
                    sessionId = row[EventsTable.sessionId],
                    timestampMs = row[EventsTable.timestampMs],
                    source = row[EventsTable.eventSource],
                    type = row[EventsTable.type],
                    payloadJson = row[EventsTable.payloadJson],
                    elapsedRealtimeNanos = row[EventsTable.elapsedRealtimeNanos],
                    seq = row[EventsTable.seq],
                    operatorActionId = row[EventsTable.operatorActionId],
                )
            }
        SessionDetailDto(session = session, events = events)
    }

    /**
     * Идемпотентная запись пачки: при повторном [idempotencyKey] возвращает прежний результат.
     */
    fun appendEventsIdempotent(
        sessionId: String,
        events: List<EventDto>,
        idempotencyKey: String?,
    ): EventsAcceptedDto = transaction {
        val exists = SessionsTable.selectAll()
            .where { SessionsTable.id eq sessionId }
            .count() > 0
        if (!exists) {
            throw NoSuchElementException("Сессия не найдена: $sessionId")
        }

        if (!idempotencyKey.isNullOrBlank()) {
            val prior = IdempotencyTable.selectAll()
                .where { IdempotencyTable.key eq idempotencyKey }
                .singleOrNull()
            if (prior != null) {
                return@transaction EventsAcceptedDto(
                    sessionId = sessionId,
                    accepted = prior[IdempotencyTable.acceptedCount],
                    duplicate = true,
                    batchId = idempotencyKey,
                )
            }
        }

        val inserted = EventsTable.batchInsert(events, ignore = true) { event ->
            this[EventsTable.id] = event.id
            this[EventsTable.sessionId] = sessionId
            this[EventsTable.timestampMs] = event.timestampMs
            this[EventsTable.eventSource] = event.source
            this[EventsTable.type] = event.type
            this[EventsTable.payloadJson] = event.payloadJson
            this[EventsTable.elapsedRealtimeNanos] = event.elapsedRealtimeNanos
            this[EventsTable.seq] = event.seq
            this[EventsTable.operatorActionId] = event.operatorActionId
        }.size

        if (!idempotencyKey.isNullOrBlank()) {
            IdempotencyTable.insert {
                it[key] = idempotencyKey
                it[IdempotencyTable.sessionId] = sessionId
                it[createdAtMs] = System.currentTimeMillis()
                it[acceptedCount] = inserted
            }
        }

        EventsAcceptedDto(
            sessionId = sessionId,
            accepted = inserted,
            duplicate = false,
            batchId = idempotencyKey,
        )
    }

    fun appendEvents(sessionId: String, events: List<EventDto>): Int =
        appendEventsIdempotent(sessionId, events, null).accepted
}

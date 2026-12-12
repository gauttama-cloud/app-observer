package ru.gauttama.appobserver.core.storage

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import ru.gauttama.appobserver.core.model.BufferBudgets
import ru.gauttama.appobserver.core.model.LocalMaskingGate
import ru.gauttama.appobserver.core.model.ObserverEvent
import ru.gauttama.appobserver.core.model.PiiMasker
import ru.gauttama.appobserver.core.model.SessionInfo

class EventRepository(
    private val eventDao: EventDao,
    private val sessionDao: SessionDao,
    private val budgets: BufferBudgets = BufferBudgets(),
) {
    /**
     * Единственная точка записи события: маскирование **до** Room
     * (приоритет выше throttle/выгрузки на вызывающей стороне тоже соблюдается).
     *
     * Структурные типы (`latency`, `voice_frustration`, маркеры сессии) не содержат
     * свободного текста пользователя — полный [PiiMasker.maskText] по JSON уничтожил бы
     * числовые поля (`latencyMs`). Для них payload пишется как есть.
     *
     * Если [LocalMaskingGate] выключен (отладка): пишем сырой payload локально и сразу
     * помечаем `uploaded=true`, чтобы сырьё **никогда** не ушло на сервер даже после
     * повторного включения маски.
     */
    suspend fun appendEvent(event: ObserverEvent) {
        val maskingActive = LocalMaskingGate.isMaskingActive()
        val sanitized = when {
            event.type in STRUCTURAL_TYPES -> event
            maskingActive -> event.copy(payloadJson = PiiMasker.maskText(event.payloadJson) ?: "{}")
            else -> event
        }
        // Сырые (debug) события — local-only: uploaded=true ⇒ upload worker их не берёт.
        val localOnly = !maskingActive && event.type !in STRUCTURAL_TYPES
        eventDao.insert(EventEntity.fromDomain(sanitized, uploaded = localOnly))
        enforceBudgets()
    }

    companion object {
        private val STRUCTURAL_TYPES = setOf(
            "latency",
            "voice_frustration",
            "tap",
            "session_started",
            "session_stopped",
        )
    }

    fun observeEvents(sessionId: String): Flow<List<ObserverEvent>> =
        eventDao.observeBySession(sessionId).map { list -> list.map { it.toDomain() } }

    suspend fun listEvents(sessionId: String): List<ObserverEvent> =
        eventDao.listBySession(sessionId).map { it.toDomain() }

    suspend fun listEventsLimited(sessionId: String, limit: Int): List<ObserverEvent> =
        listEvents(sessionId).take(limit)

    /** Только ещё не выгруженные события (для инкрементального flush). */
    suspend fun listUnuploadedEvents(sessionId: String, limit: Int): List<ObserverEvent> =
        eventDao.listUnuploadedBySession(sessionId, limit).map { it.toDomain() }

    suspend fun countUnuploadedEvents(sessionId: String): Int =
        eventDao.countUnuploadedBySession(sessionId)

    suspend fun markEventsUploaded(eventIds: List<String>) {
        if (eventIds.isEmpty()) return
        // Room IN (:ids) — чанками, чтобы не упираться в лимит SQLite.
        eventIds.chunked(500).forEach { chunk ->
            eventDao.markUploaded(chunk)
        }
    }

    suspend fun upsertSession(session: SessionInfo) {
        sessionDao.upsert(SessionEntity.fromDomain(session))
    }

    suspend fun stopSession(sessionId: String, endedAtMs: Long) {
        sessionDao.markStopped(sessionId, endedAtMs)
    }

    /** Закрыть все ACTIVE (orphan после force-stop). */
    suspend fun stopAllActiveSessions(endedAtMs: Long = System.currentTimeMillis()): Int =
        sessionDao.stopAllActive(endedAtMs)

    /** Закрыть ACTIVE кроме текущей. */
    suspend fun stopOtherActiveSessions(
        exceptSessionId: String,
        endedAtMs: Long = System.currentTimeMillis(),
    ): Int = sessionDao.stopOtherActive(endedAtMs, exceptSessionId)

    fun observeSessions(): Flow<List<SessionInfo>> =
        sessionDao.observeAll().map { list -> list.map { it.toDomain() } }

    suspend fun deleteAllLocalData() {
        eventDao.deleteAll()
        sessionDao.deleteAll()
    }

    suspend fun enforceBudgets(nowMs: Long = System.currentTimeMillis()) {
        eventDao.deleteOlderThan(nowMs - budgets.ttlMs)
        val total = eventDao.countAll()
        if (total > budgets.maxEvents) {
            eventDao.deleteOldest(total - budgets.maxEvents)
        }
    }
}

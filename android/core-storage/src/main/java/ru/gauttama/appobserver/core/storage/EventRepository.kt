package ru.gauttama.appobserver.core.storage

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import ru.gauttama.appobserver.core.model.BufferBudgets
import ru.gauttama.appobserver.core.model.ObserverEvent
import ru.gauttama.appobserver.core.model.SessionInfo

class EventRepository(
    private val eventDao: EventDao,
    private val sessionDao: SessionDao,
    private val budgets: BufferBudgets = BufferBudgets(),
) {
    suspend fun appendEvent(event: ObserverEvent) {
        eventDao.insert(EventEntity.fromDomain(event))
        enforceBudgets()
    }

    fun observeEvents(sessionId: String): Flow<List<ObserverEvent>> =
        eventDao.observeBySession(sessionId).map { list -> list.map { it.toDomain() } }

    suspend fun listEvents(sessionId: String): List<ObserverEvent> =
        eventDao.listBySession(sessionId).map { it.toDomain() }

    suspend fun upsertSession(session: SessionInfo) {
        sessionDao.upsert(SessionEntity.fromDomain(session))
    }

    suspend fun stopSession(sessionId: String, endedAtMs: Long) {
        sessionDao.markStopped(sessionId, endedAtMs)
    }

    fun observeSessions(): Flow<List<SessionInfo>> =
        sessionDao.observeAll().map { list -> list.map { it.toDomain() } }

    suspend fun deleteAllLocalData() {
        eventDao.deleteAll()
        sessionDao.deleteAll()
    }

    /** TTL + лимит размера буфера. */
    suspend fun enforceBudgets(nowMs: Long = System.currentTimeMillis()) {
        eventDao.deleteOlderThan(nowMs - budgets.ttlMs)
        val total = eventDao.countAll()
        if (total > budgets.maxEvents) {
            eventDao.deleteOldest(total - budgets.maxEvents)
        }
    }
}


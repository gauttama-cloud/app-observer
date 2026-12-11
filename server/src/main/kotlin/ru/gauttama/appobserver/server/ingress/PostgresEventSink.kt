package ru.gauttama.appobserver.server.ingress

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.gauttama.appobserver.server.db.SessionRepository
import ru.gauttama.appobserver.server.models.EventDto
import ru.gauttama.appobserver.server.models.EventsAcceptedDto

class PostgresEventSink : EventSink {
    override suspend fun persist(
        sessionId: String,
        events: List<EventDto>,
        idempotencyKey: String?,
    ): EventsAcceptedDto = withContext(Dispatchers.IO) {
        SessionRepository.appendEventsIdempotent(sessionId, events, idempotencyKey)
    }
}

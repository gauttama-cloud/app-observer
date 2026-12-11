package ru.gauttama.appobserver.server.ingress

import ru.gauttama.appobserver.server.models.EventDto
import ru.gauttama.appobserver.server.models.EventsAcceptedDto

class PostgresEventQueue(
    private val sink: EventSink = PostgresEventSink(),
) : EventQueue {
    override suspend fun enqueue(
        sessionId: String,
        events: List<EventDto>,
        idempotencyKey: String?,
    ): EventsAcceptedDto = sink.persist(sessionId, events, idempotencyKey)
}

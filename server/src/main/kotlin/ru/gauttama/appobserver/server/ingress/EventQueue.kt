package ru.gauttama.appobserver.server.ingress

import ru.gauttama.appobserver.server.models.EventDto
import ru.gauttama.appobserver.server.models.EventsAcceptedDto

/**
 * Точка приёма пачки событий на границе REST.
 *
 * Отделяет HTTP-слой от способа доставки/сохранения:
 * по умолчанию — [PostgresEventQueue] (напрямую в PostgreSQL).
 * Позже можно подставить реализацию через Kafka / Redis Streams
 * без переделки маршрутов.
 */
interface EventQueue {
    suspend fun enqueue(
        sessionId: String,
        events: List<EventDto>,
        idempotencyKey: String? = null,
    ): EventsAcceptedDto
}

/**
 * Сторона обработки/сохранения после приёма.
 */
interface EventSink {
    suspend fun persist(
        sessionId: String,
        events: List<EventDto>,
        idempotencyKey: String? = null,
    ): EventsAcceptedDto
}

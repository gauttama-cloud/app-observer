package ru.gauttama.appobserver.collector.accessibility

import ru.gauttama.appobserver.core.model.ObserverEvent

/**
 * Приёмник событий от коллекторов. Реализация живёт в :app и пишет в Room.
 */
fun interface EventSink {
    suspend fun emit(event: ObserverEvent)
}

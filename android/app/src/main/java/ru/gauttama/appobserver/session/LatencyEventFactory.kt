package ru.gauttama.appobserver.session

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import ru.gauttama.appobserver.core.model.EventClock
import ru.gauttama.appobserver.core.model.EventSource
import ru.gauttama.appobserver.core.model.LatencyObservation
import ru.gauttama.appobserver.core.model.ObserverEvent
import java.util.UUID

/** Сборка событий latency / voice_frustration без сырого текста. */
object LatencyEventFactory {

    fun latency(
        sessionId: String,
        observation: LatencyObservation,
        clock: EventClock = EventClock.system(),
    ): ObserverEvent {
        val id = UUID.randomUUID().toString()
        val payload = buildJsonObject {
            put("latencyMs", observation.latencyMs)
            put("actionType", observation.actionType)
            put("packageName", observation.packageName)
            // Только класс/имя окна — без текстов UI.
            put("screenClass", observation.screenClass)
            put("hung", observation.hung)
            put("actionAtMs", observation.actionAtMs)
            if (observation.relatedActionEventId != null) {
                put("relatedTapEventId", observation.relatedActionEventId)
            }
        }.toString()
        val stamp = clock.stamp()
        return ObserverEvent(
            id = id,
            sessionId = sessionId,
            timestampMs = observation.resolvedAtMs,
            source = EventSource.SYSTEM,
            type = TYPE_LATENCY,
            payloadJson = payload,
            elapsedRealtimeNanos = stamp.elapsedRealtimeNanos,
        )
    }

    fun voiceFrustration(
        sessionId: String,
        detectedAtMs: Long,
        nearestLatencyEventId: String?,
        nearestLatencyAtMs: Long?,
        clock: EventClock = EventClock.system(),
    ): ObserverEvent {
        val payload = buildJsonObject {
            if (nearestLatencyEventId != null) {
                put("nearestLatencyEventId", nearestLatencyEventId)
            }
            if (nearestLatencyAtMs != null) {
                put(
                    "nearestLatencyMsAgo",
                    (detectedAtMs - nearestLatencyAtMs).coerceAtLeast(0L),
                )
            }
        }.toString()
        val stamp = clock.stamp()
        return ObserverEvent(
            id = UUID.randomUUID().toString(),
            sessionId = sessionId,
            timestampMs = detectedAtMs,
            source = EventSource.VOICE,
            type = TYPE_VOICE_FRUSTRATION,
            payloadJson = payload,
            elapsedRealtimeNanos = stamp.elapsedRealtimeNanos,
        )
    }

    const val TYPE_LATENCY = "latency"
    const val TYPE_VOICE_FRUSTRATION = "voice_frustration"
}

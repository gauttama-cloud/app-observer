package ru.gauttama.appobserver.core.storage

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import ru.gauttama.appobserver.core.model.EventSource
import ru.gauttama.appobserver.core.model.ObserverEvent

@Entity(
    tableName = "events",
    indices = [
        Index(value = ["sessionId"]),
        Index(value = ["timestampMs"]),
        Index(value = ["sessionId", "seq"]),
        Index(value = ["elapsedRealtimeNanos"]),
    ],
)
data class EventEntity(
    @PrimaryKey val id: String,
    val sessionId: String,
    val timestampMs: Long,
    val source: String,
    val type: String,
    val payloadJson: String,
    val elapsedRealtimeNanos: Long = 0L,
    val seq: Long = 0L,
    val operatorActionId: String? = null,
    /** Успешно отправлено на сервер (инкрементальный flush без дублей). */
    val uploaded: Boolean = false,
) {
    fun toDomain(): ObserverEvent = ObserverEvent(
        id = id,
        sessionId = sessionId,
        timestampMs = timestampMs,
        source = EventSource.valueOf(source),
        type = type,
        payloadJson = payloadJson,
        elapsedRealtimeNanos = elapsedRealtimeNanos,
        seq = seq,
        operatorActionId = operatorActionId,
    )

    companion object {
        fun fromDomain(event: ObserverEvent, uploaded: Boolean = false): EventEntity = EventEntity(
            id = event.id,
            sessionId = event.sessionId,
            timestampMs = event.timestampMs,
            source = event.source.name,
            type = event.type,
            payloadJson = event.payloadJson,
            elapsedRealtimeNanos = event.elapsedRealtimeNanos,
            seq = event.seq,
            operatorActionId = event.operatorActionId,
            uploaded = uploaded,
        )
    }
}

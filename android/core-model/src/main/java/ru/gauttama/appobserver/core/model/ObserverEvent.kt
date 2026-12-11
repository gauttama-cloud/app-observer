package ru.gauttama.appobserver.core.model

import kotlinx.serialization.Serializable
import java.util.UUID

/**
 * Единая модель события журнала сессии.
 *
 * [payloadJson] — произвольный JSON с деталями типа события.
 * Поля паролей должны маскироваться до записи (см. [PasswordMasker]).
 *
 * Временная синхронизация с OperatorBot:
 * - [timestampMs] — wall-clock UTC epoch ms;
 * - [elapsedRealtimeNanos] — монотонная метка (`elapsedRealtimeNanos`);
 * - [seq] — порядок записи в сессии;
 * - [operatorActionId] — внешний id действия робота (nullable, без реализации бота).
 */
@Serializable
data class ObserverEvent(
    val id: String,
    val sessionId: String,
    /** Wall-clock UTC epoch milliseconds. */
    val timestampMs: Long,
    val source: EventSource,
    val type: String,
    val payloadJson: String,
    /** Монотонные наносекунды с загрузки устройства. */
    val elapsedRealtimeNanos: Long = 0L,
    /** Порядковый номер в сессии (1-based); 0 = ещё не проставлен. */
    val seq: Long = 0L,
    /**
     * Корреляционный идентификатор действия OperatorBot.
     * null, пока бот не передаёт id; Observer сам действия не генерирует.
     */
    val operatorActionId: String? = null,
) {
    companion object {
        /**
         * Собирает событие с единой парой меток времени.
         * [seq] и [operatorActionId] обычно проставляет sink сессии.
         */
        fun create(
            sessionId: String,
            source: EventSource,
            type: String,
            payloadJson: String,
            id: String = UUID.randomUUID().toString(),
            clock: EventClock = EventClock.system(),
            seq: Long = 0L,
            operatorActionId: String? = null,
        ): ObserverEvent {
            val stamp = clock.stamp()
            return ObserverEvent(
                id = id,
                sessionId = sessionId,
                timestampMs = stamp.wallClockUtcMs,
                source = source,
                type = type,
                payloadJson = payloadJson,
                elapsedRealtimeNanos = stamp.elapsedRealtimeNanos,
                seq = seq,
                operatorActionId = operatorActionId,
            )
        }
    }
}

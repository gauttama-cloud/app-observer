package ru.gauttama.appobserver.core.model

import android.os.SystemClock

/**
 * Единые часы для привязки событий Observer ↔ OperatorBot.
 *
 * - [wallClockUtcMs] — wall-clock UTC epoch ms (`System.currentTimeMillis`).
 * - [elapsedRealtimeNanos] — монотонные наносекунды с загрузки
 *   (`SystemClock.elapsedRealtimeNanos`), не прыгают при NTP/ручной смене времени.
 */
fun interface EventClock {
    fun stamp(): EventTimeStamp

    companion object {
        /** Продакшен: wall UTC + elapsedRealtimeNanos. */
        fun system(): EventClock = EventClock {
            EventTimeStamp(
                wallClockUtcMs = System.currentTimeMillis(),
                elapsedRealtimeNanos = safeElapsedRealtimeNanos(),
            )
        }

        /** Фиксированная метка для unit-тестов (без Android runtime). */
        fun fixed(wallClockUtcMs: Long, elapsedRealtimeNanos: Long): EventClock =
            EventClock {
                EventTimeStamp(
                    wallClockUtcMs = wallClockUtcMs,
                    elapsedRealtimeNanos = elapsedRealtimeNanos,
                )
            }

        /**
         * На устройстве — [SystemClock.elapsedRealtimeNanos].
         * В JVM unit-тестах без Robolectric — fallback на [System.nanoTime].
         */
        fun safeElapsedRealtimeNanos(): Long =
            try {
                SystemClock.elapsedRealtimeNanos()
            } catch (_: Throwable) {
                System.nanoTime()
            }
    }
}

/** Пара меток времени на одно событие. */
data class EventTimeStamp(
    val wallClockUtcMs: Long,
    val elapsedRealtimeNanos: Long,
)

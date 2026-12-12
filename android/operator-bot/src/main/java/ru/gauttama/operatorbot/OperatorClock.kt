package ru.gauttama.operatorbot

import ru.gauttama.appobserver.core.model.EventClock
import ru.gauttama.appobserver.core.model.EventTimeStamp

/**
 * Часы бота = те же метки, что у Observer (wall UTC + elapsedRealtimeNanos).
 */
fun interface OperatorClock {
    fun stamp(): EventTimeStamp

    companion object {
        fun system(): OperatorClock = OperatorClock { EventClock.system().stamp() }

        fun fixed(wallClockUtcMs: Long, elapsedRealtimeNanos: Long): OperatorClock =
            OperatorClock {
                EventTimeStamp(wallClockUtcMs, elapsedRealtimeNanos)
            }

        /** Продвигает monotonic/wall на каждый stamp (для unit-тестов сценариев). */
        fun sequence(
            startWallUtcMs: Long,
            startElapsedNanos: Long,
            stepWallMs: Long = 10L,
            stepElapsedNanos: Long = 1_000_000L,
        ): OperatorClock {
            var wall = startWallUtcMs
            var elapsed = startElapsedNanos
            return OperatorClock {
                val stamp = EventTimeStamp(wall, elapsed)
                wall += stepWallMs
                elapsed += stepElapsedNanos
                stamp
            }
        }
    }
}

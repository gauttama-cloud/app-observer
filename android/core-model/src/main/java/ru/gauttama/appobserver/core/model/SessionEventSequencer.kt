package ru.gauttama.appobserver.core.model

import java.util.concurrent.atomic.AtomicLong

/**
 * Порядковый номер события внутри сессии (1, 2, 3…).
 * Потокобезопасен; сбрасывается при старте новой сессии.
 */
class SessionEventSequencer {
    private val next = AtomicLong(0)

    /** Следующий seq (начиная с 1). */
    fun next(): Long = next.incrementAndGet()

    fun current(): Long = next.get()

    fun reset() {
        next.set(0)
    }
}

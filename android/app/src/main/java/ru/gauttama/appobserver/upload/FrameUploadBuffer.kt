package ru.gauttama.appobserver.upload

import ru.gauttama.appobserver.core.model.MaskedFrame
import java.util.ArrayDeque

/**
 * Локальная очередь замаскированных кадров до выгрузки на /sessions/{id}/frames.
 * Без masked=true кадр не принимается (контракт [MaskedFrame]).
 */
object FrameUploadBuffer {
    private val lock = Any()
    private val queue = ArrayDeque<MaskedFrame>()
    private const val MAX = 200

    fun enqueue(frame: MaskedFrame) {
        require(frame.masked)
        synchronized(lock) {
            while (queue.size >= MAX) queue.removeFirst()
            queue.addLast(frame)
        }
    }

    fun drain(limit: Int = 20): List<MaskedFrame> = synchronized(lock) {
        buildList {
            repeat(minOf(limit, queue.size)) {
                add(queue.removeFirst())
            }
        }
    }

    fun clear() = synchronized(lock) { queue.clear() }

    fun size(): Int = synchronized(lock) { queue.size }
}

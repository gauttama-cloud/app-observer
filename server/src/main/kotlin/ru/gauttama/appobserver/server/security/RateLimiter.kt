package ru.gauttama.appobserver.server.security

import java.util.concurrent.ConcurrentHashMap

/**
 * Простой in-memory rate limiter по анонимному device token.
 * Каркас: скользящее окно на процесс; для кластера — Redis.
 */
class RateLimiter(
    private val maxRequests: Int = 60,
    private val windowMs: Long = 60_000,
) {
    private data class Window(var startMs: Long, var count: Int)

    private val windows = ConcurrentHashMap<String, Window>()

    fun tryAcquire(deviceToken: String, nowMs: Long = System.currentTimeMillis()): Boolean {
        val key = deviceToken.ifBlank { "anonymous" }
        val window = windows.compute(key) { _, existing ->
            if (existing == null || nowMs - existing.startMs > windowMs) {
                Window(nowMs, 1)
            } else {
                existing.count += 1
                existing
            }
        }!!
        return window.count <= maxRequests
    }
}

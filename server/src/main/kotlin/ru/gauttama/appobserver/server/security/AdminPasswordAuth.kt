package ru.gauttama.appobserver.server.security

import at.favre.lib.crypto.bcrypt.BCrypt
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap

/**
 * Админ-пароль для экрана тоглов (AO-26).
 * Fail-closed: без [ADMIN_PASSWORD_HASH] логин запрещён (503).
 * Пароль Ilia задаёт сам через scripts/set-admin-password.sh — в репо/чате не хранится.
 */
class AdminPasswordAuth(
    private val passwordHash: String?,
) {
    fun isConfigured(): Boolean = !passwordHash.isNullOrBlank()

    fun verify(password: String): Boolean {
        val hash = passwordHash ?: return false
        if (password.isEmpty()) return false
        return runCatching {
            BCrypt.verifyer().verify(password.toCharArray(), hash).verified
        }.getOrDefault(false)
    }

    companion object {
        fun fromEnv(): AdminPasswordAuth =
            AdminPasswordAuth(System.getenv("ADMIN_PASSWORD_HASH")?.trim()?.ifBlank { null })

        fun hashPassword(password: String): String =
            BCrypt.withDefaults().hashToString(12, password.toCharArray())
    }
}

data class AdminSession(
    val token: String,
    val expiresAtMs: Long,
)

class AdminSessionStore(
    private val ttlMs: Long = 12L * 60L * 60L * 1000L,
) {
    private val sessions = ConcurrentHashMap<String, AdminSession>()
    private val random = SecureRandom()

    fun create(nowMs: Long = System.currentTimeMillis()): AdminSession {
        val bytes = ByteArray(32)
        random.nextBytes(bytes)
        val token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        val session = AdminSession(token = token, expiresAtMs = nowMs + ttlMs)
        sessions[token] = session
        return session
    }

    fun valid(token: String?, nowMs: Long = System.currentTimeMillis()): Boolean {
        if (token.isNullOrBlank()) return false
        val s = sessions[token] ?: return false
        if (s.expiresAtMs < nowMs) {
            sessions.remove(token)
            return false
        }
        return true
    }

    fun revoke(token: String?) {
        if (!token.isNullOrBlank()) sessions.remove(token)
    }
}

/** Rate limit для login по ключу (IP / device). */
class LoginRateLimiter(
    private val maxAttempts: Int = 10,
    private val windowMs: Long = 60_000,
) {
    private data class Window(var startMs: Long, var count: Int)

    private val windows = ConcurrentHashMap<String, Window>()

    fun tryAcquire(key: String, nowMs: Long = System.currentTimeMillis()): Boolean {
        val window = windows.compute(key.ifBlank { "anon" }) { _, existing ->
            if (existing == null || nowMs - existing.startMs > windowMs) {
                Window(nowMs, 1)
            } else {
                existing.count += 1
                existing
            }
        }!!
        return window.count <= maxAttempts
    }
}

package ru.gauttama.appobserver.server.distribution

/**
 * Маскирование email сотрудников для логов и UI.
 * `alice@example.com` → `a***@example.com`
 */
object EmailMasker {
    fun mask(email: String?): String {
        if (email.isNullOrBlank()) return "***"
        val normalized = email.trim()
        val at = normalized.indexOf('@')
        if (at <= 0 || at == normalized.lastIndex) return "***"
        val local = normalized.substring(0, at)
        val domain = normalized.substring(at + 1)
        val visible = local.first()
        return "$visible***@$domain"
    }

    fun normalize(email: String): String = email.trim().lowercase()
}

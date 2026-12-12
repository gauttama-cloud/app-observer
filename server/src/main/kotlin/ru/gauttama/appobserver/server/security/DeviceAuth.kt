package ru.gauttama.appobserver.server.security

/**
 * Авторизация устройств по заголовку `X-Device-Token`.
 *
 * Источники ключей из env (оба опциональны, но хотя бы один обязателен в проде):
 * - `DEVICE_SHARED_KEY` — общий ключ для всех устройств;
 * - `DEVICE_ALLOWED_TOKENS` — список токенов через запятую (по одному на устройство).
 *
 * В тестах без ключей принимается любой непустой токен.
 */
class DeviceAuth(
    private val allowedTokens: Set<String>,
    private val enforceAllowlist: Boolean,
) {
    fun requireValid(token: String?) {
        val value = token?.trim().orEmpty()
        if (value.isEmpty()) {
            throw UnauthorizedException("Требуется заголовок X-Device-Token")
        }
        if (!enforceAllowlist) {
            return
        }
        if (value !in allowedTokens) {
            throw UnauthorizedException("Неверный X-Device-Token")
        }
    }

    companion object {
        fun fromEnv(testing: Boolean = false): DeviceAuth {
            val shared = System.getenv("DEVICE_SHARED_KEY").orEmpty().trim()
            val listed = System.getenv("DEVICE_ALLOWED_TOKENS").orEmpty()
                .split(',')
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .toSet()
            val allowed = buildSet {
                if (shared.isNotEmpty()) add(shared)
                addAll(listed)
            }
            // Прод: без ключей — отклоняем всё (enforce пустого списка).
            // Тесты без env: принимаем любой непустой токен.
            val enforce = when {
                allowed.isNotEmpty() -> true
                testing -> false
                else -> true
            }
            return DeviceAuth(allowedTokens = allowed, enforceAllowlist = enforce)
        }
    }
}

class UnauthorizedException(message: String) : RuntimeException(message)

/** Fail-closed: админ-пароль не сконфигурирован (нет ADMIN_PASSWORD_HASH). */
class ServiceUnavailableException(message: String) : RuntimeException(message)

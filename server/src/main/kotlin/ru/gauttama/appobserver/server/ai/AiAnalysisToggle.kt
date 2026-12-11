package ru.gauttama.appobserver.server.ai

import java.util.concurrent.atomic.AtomicBoolean

/**
 * Глобальный тумблер ИИ-анализа.
 * Стартовое значение из `AI_ANALYSIS_ENABLED` (по умолчанию выключен).
 * Админ-эндпоинт может переключать без перезапуска.
 */
class AiAnalysisToggle(
    initialEnabled: Boolean = envDefault(),
) {
    private val enabled = AtomicBoolean(initialEnabled)

    fun isEnabled(): Boolean = enabled.get()

    fun setEnabled(value: Boolean) {
        enabled.set(value)
    }

    companion object {
        fun envDefault(): Boolean =
            System.getenv("AI_ANALYSIS_ENABLED")
                ?.equals("true", ignoreCase = true) == true
    }
}

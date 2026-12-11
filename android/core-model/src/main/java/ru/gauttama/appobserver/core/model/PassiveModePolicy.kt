package ru.gauttama.appobserver.core.model

/**
 * Политика строго пассивного наблюдения: только слушаем Accessibility-события,
 * ничего не вводим и не жестикулируем от имени службы.
 */
object PassiveModePolicy {
    /** Вызовы/символы, запрещённые в коллекторах и session wiring. */
    val FORBIDDEN_SOURCE_TOKENS: List<String> = listOf(
        "dispatchGesture(",
        "GestureDescription",
        "injectInputEvent(",
        "Instrumentation().sendPointerSync",
        // Узкий запрет на performAction у AccessibilityNodeInfo / Service:
        ".performAction(",
        "performGlobalAction(",
        "GLOBAL_ACTION_",
    )

    /**
     * @return список найденных запрещённых токенов (пустой = ok).
     * Игнорирует строки-комментарии, начинающиеся с `//` после trim.
     */
    fun findForbiddenTokens(source: String): List<String> {
        val hits = mutableListOf<String>()
        for (line in source.lineSequence()) {
            val trimmed = line.trim()
            if (trimmed.startsWith("//") || trimmed.startsWith("*") || trimmed.startsWith("/*")) {
                continue
            }
            for (token in FORBIDDEN_SOURCE_TOKENS) {
                if (token in line) hits += token
            }
        }
        return hits.distinct()
    }
}

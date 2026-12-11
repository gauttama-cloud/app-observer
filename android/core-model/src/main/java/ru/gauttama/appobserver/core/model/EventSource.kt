package ru.gauttama.appobserver.core.model

/**
 * Источник события на общей временной шкале сессии.
 */
enum class EventSource {
    /** События целевого приложения (AccessibilityService). */
    TARGET_APP,

    /** Действия оператора: тапы, свайпы, ввод текста. */
    OPERATOR,

    /** Голосовые комментарии с расшифровкой. */
    VOICE,

    /** Служебные события клиента (старт/стоп сессии и т.п.). */
    SYSTEM,
}

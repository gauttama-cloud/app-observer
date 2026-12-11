package ru.gauttama.operatorbot

import kotlinx.serialization.Serializable

/**
 * Разрешённые типы действий бота (allowlist).
 * Заказы / оплаты / подтверждения покупок сюда не входят намеренно.
 */
@Serializable
enum class OperatorActionType {
    /** Запуск целевого приложения. */
    LAUNCH_APP,

    /** Тап по стрелке «предыдущий день». */
    TAP_CALENDAR_PREV_DAY,

    /** Тап по стрелке «следующий день». */
    TAP_CALENDAR_NEXT_DAY,

    /** Безопасный тап навигации (вкладка/назад без покупки). */
    TAP_NAVIGATION,

    /** Пауза между шагами. */
    WAIT,

    /** Фиксация аварийной остановки safety-gate. */
    SAFETY_STOP,
}

/**
 * Статус записи действия в журнале корреляции.
 */
@Serializable
enum class ActionStatus {
    OK,
    STOPPED,
    FAILED,
}

package ru.gauttama.universaltester.scenario

import kotlinx.serialization.Serializable

/**
 * Универсальные шаги тестировщика.
 * Выполняет только OperatorBot / DeviceDriver; App Observer шаги не исполняет.
 */
@Serializable
enum class StepType {
    /** Запуск целевого приложения (package + optional activity). */
    LAUNCH_APP,

    /** Тап по координатам экрана. */
    TAP,

    /** Свайп между двумя точками. */
    SWIPE,

    /** Пауза (мс в [ScenarioStep.waitMs]). */
    WAIT,

    /** Системная кнопка «Назад» (через драйвер оператора). */
    PRESS_BACK,

    /** Системная кнопка Home (через драйвер оператора). */
    PRESS_HOME,
}

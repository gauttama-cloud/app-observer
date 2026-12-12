package ru.gauttama.universaltester.scenario

import kotlinx.serialization.Serializable
import ru.gauttama.universaltester.assertion.EventAssertionSpec

/**
 * Описание сценария прогона любого приложения из allowlist.
 * Не привязан к конкретному продукту (MSK Field и т.п. — только профиль данных).
 */
@Serializable
data class TestScenario(
    val id: String,
    val name: String,
    /** Основной целевой package. */
    val targetPackage: String,
    /** Пакеты для allowlist Observer (пассивный сбор). */
    val allowlistPackages: List<String> = emptyList(),
    val steps: List<ScenarioStep>,
    /** Проверки по всей сессии после всех шагов. */
    val assertions: List<EventAssertionSpec> = emptyList(),
    val maxDurationMs: Long = 120_000L,
) {
    init {
        require(id.isNotBlank()) { "scenario.id обязателен" }
        require(name.isNotBlank()) { "scenario.name обязателен" }
        require(targetPackage.isNotBlank()) { "scenario.targetPackage обязателен" }
        require(steps.isNotEmpty()) { "scenario.steps не пустой" }
        require(maxDurationMs > 0L) { "maxDurationMs > 0" }
        val ids = steps.map { it.id }
        require(ids.size == ids.toSet().size) { "step.id должны быть уникальны" }
    }

    fun resolvedAllowlist(): List<String> =
        (allowlistPackages.ifEmpty { listOf(targetPackage) }).distinct()
}

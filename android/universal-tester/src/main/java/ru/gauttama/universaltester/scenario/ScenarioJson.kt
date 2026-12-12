package ru.gauttama.universaltester.scenario

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Сериализация сценариев (файлы / выгрузка). */
object ScenarioJson {
    val format: Json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encode(scenario: TestScenario): String = format.encodeToString(scenario)

    fun decode(text: String): TestScenario = format.decodeFromString(text)
}

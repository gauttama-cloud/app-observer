package ru.gauttama.universaltester.report

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

object ReportJson {
    val format: Json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encode(report: TestRunReport): String = format.encodeToString(report)

    fun decode(text: String): TestRunReport = format.decodeFromString(text)
}

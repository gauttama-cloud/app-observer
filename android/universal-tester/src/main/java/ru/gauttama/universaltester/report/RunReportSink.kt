package ru.gauttama.universaltester.report

/**
 * Приём результатов прогона (локально или на сервер).
 * Реализации не должны содержать сырые ПДн — отчёт строится из уже маскированных событий.
 */
interface RunReportSink {
    fun save(report: TestRunReport): RunReportAccepted
}

data class RunReportAccepted(
    val runId: String,
    val stored: Boolean,
    val duplicate: Boolean = false,
)

/** In-memory sink для unit-тестов и локального стенда. */
class InMemoryRunReportSink : RunReportSink {
    private val byId = LinkedHashMap<String, TestRunReport>()

    override fun save(report: TestRunReport): RunReportAccepted {
        val existed = byId.containsKey(report.runId)
        if (!existed) {
            byId[report.runId] = report
        }
        return RunReportAccepted(
            runId = report.runId,
            stored = true,
            duplicate = existed,
        )
    }

    fun get(runId: String): TestRunReport? = byId[runId]

    fun all(): List<TestRunReport> = byId.values.toList()

    fun clear() = byId.clear()
}

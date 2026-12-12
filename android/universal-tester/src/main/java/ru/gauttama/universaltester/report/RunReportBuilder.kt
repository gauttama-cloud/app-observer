package ru.gauttama.universaltester.report

import ru.gauttama.appobserver.core.model.ObserverEvent
import ru.gauttama.universaltester.assertion.AssertionContext
import ru.gauttama.universaltester.assertion.AssertionStatus
import ru.gauttama.universaltester.assertion.EventAssertionEngine
import ru.gauttama.universaltester.assertion.StepTimeWindow
import ru.gauttama.universaltester.scenario.TestScenario
import java.util.UUID

/**
 * Собирает [TestRunReport] из сценария, результатов шагов и журнала Observer.
 */
object RunReportBuilder {

    fun build(
        scenario: TestScenario,
        stepResults: List<StepResult>,
        events: List<ObserverEvent>,
        startedAtMs: Long,
        endedAtMs: Long,
        runId: String = UUID.randomUUID().toString(),
        observerSessionId: String? = events.firstOrNull()?.sessionId,
        deviceHint: String? = "eva",
        stopReason: String? = null,
    ): TestRunReport {
        val windows = stepResults
            .filter { it.startedElapsedRealtimeNanos > 0L || it.endedElapsedRealtimeNanos > 0L }
            .associate {
                it.stepId to StepTimeWindow(
                    stepId = it.stepId,
                    startedElapsedRealtimeNanos = it.startedElapsedRealtimeNanos,
                    endedElapsedRealtimeNanos = maxOf(
                        it.endedElapsedRealtimeNanos,
                        it.startedElapsedRealtimeNanos,
                    ),
                )
            }
        val context = AssertionContext(stepWindows = windows)
        val scenarioOutcomes = EventAssertionEngine.evaluateAll(
            specs = scenario.assertions,
            events = events,
            context = context,
        )
        val stepAssertionFailed = stepResults.any { step ->
            step.assertionResults.any { it.status == AssertionStatus.FAILED } ||
                step.status == StepStatus.FAILED
        }
        val scenarioFailed = scenarioOutcomes.any { it.status == AssertionStatus.FAILED }
        val stopped = stepResults.any { it.status == StepStatus.STOPPED } || stopReason != null

        val status = when {
            stopped -> RunStatus.STOPPED
            stepAssertionFailed || scenarioFailed -> RunStatus.FAILED
            else -> RunStatus.PASSED
        }

        return TestRunReport(
            runId = runId,
            scenarioId = scenario.id,
            scenarioName = scenario.name,
            targetPackage = scenario.targetPackage,
            observerSessionId = observerSessionId,
            startedAtMs = startedAtMs,
            endedAtMs = endedAtMs,
            status = status,
            stepResults = stepResults,
            assertionResults = scenarioOutcomes,
            observerEventCount = events.size,
            payloadsMasked = true,
            deviceHint = deviceHint,
            stopReason = stopReason,
        )
    }
}

package ru.gauttama.universaltester

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.gauttama.appobserver.core.model.EventSource
import ru.gauttama.appobserver.core.model.ObserverEvent
import ru.gauttama.universaltester.assertion.AssertionKind
import ru.gauttama.universaltester.assertion.AssertionOutcome
import ru.gauttama.universaltester.assertion.AssertionStatus
import ru.gauttama.universaltester.assertion.EventAssertionEngine
import ru.gauttama.universaltester.assertion.EventAssertionSpec
import ru.gauttama.universaltester.report.InMemoryRunReportSink
import ru.gauttama.universaltester.report.ReportJson
import ru.gauttama.universaltester.report.RunReportBuilder
import ru.gauttama.universaltester.report.RunStatus
import ru.gauttama.universaltester.report.StepResult
import ru.gauttama.universaltester.report.StepStatus
import ru.gauttama.universaltester.scenario.SampleScenarios
import ru.gauttama.universaltester.scenario.StepType

class RunReportBuilderTest {

    @Test
    fun `builder marks passed and sink stores idempotently`() {
        val scenario = SampleScenarios.smokeLaunchAndNavigate()
        val events = listOf(
            ObserverEvent(
                id = "e1",
                sessionId = "sess-1",
                timestampMs = 1_700_000_000_100L,
                source = EventSource.TARGET_APP,
                type = "window_state_changed",
                payloadJson = "{}",
                elapsedRealtimeNanos = 150,
                seq = 1,
            ),
        )
        val stepLaunchExpect = EventAssertionEngine.evaluate(
            EventAssertionSpec(
                kind = AssertionKind.EVENT_TYPE_PRESENT,
                eventType = "window_state_changed",
                afterStepId = "launch",
            ),
            events,
            ru.gauttama.universaltester.assertion.AssertionContext(
                stepWindows = mapOf(
                    "launch" to ru.gauttama.universaltester.assertion.StepTimeWindow(
                        "launch",
                        100,
                        200,
                    ),
                ),
            ),
        )
        val steps = listOf(
            StepResult(
                stepId = "launch",
                type = StepType.LAUNCH_APP,
                status = StepStatus.OK,
                startedElapsedRealtimeNanos = 100,
                endedElapsedRealtimeNanos = 200,
                assertionResults = listOf(stepLaunchExpect),
            ),
            StepResult(stepId = "swipe_up", type = StepType.SWIPE, status = StepStatus.OK),
            StepResult(stepId = "wait", type = StepType.WAIT, status = StepStatus.OK),
            StepResult(stepId = "back", type = StepType.PRESS_BACK, status = StepStatus.OK),
            StepResult(stepId = "home", type = StepType.PRESS_HOME, status = StepStatus.OK),
        )
        val report = RunReportBuilder.build(
            scenario = scenario,
            stepResults = steps,
            events = events,
            startedAtMs = 1_700_000_000_000L,
            endedAtMs = 1_700_000_000_500L,
            runId = "run-1",
            deviceHint = "eva",
        )
        assertEquals(RunStatus.PASSED, report.status)
        assertTrue(report.payloadsMasked)
        assertEquals("eva", report.deviceHint)

        val sink = InMemoryRunReportSink()
        val first = sink.save(report)
        val second = sink.save(report)
        assertTrue(first.stored && !first.duplicate)
        assertTrue(second.stored && second.duplicate)
        assertEquals(report, sink.get("run-1"))

        val roundTrip = ReportJson.decode(ReportJson.encode(report))
        assertEquals(report.runId, roundTrip.runId)
        assertEquals(report.status, roundTrip.status)
    }

    @Test
    fun `failed assertion yields FAILED status`() {
        val scenario = SampleScenarios.smokeLaunchAndNavigate(
            targetPackage = "org.example.app",
        )
        val report = RunReportBuilder.build(
            scenario = scenario,
            stepResults = listOf(
                StepResult(
                    stepId = "launch",
                    type = StepType.LAUNCH_APP,
                    status = StepStatus.OK,
                    assertionResults = listOf(
                        AssertionOutcome(
                            kind = AssertionKind.EVENT_TYPE_PRESENT,
                            status = AssertionStatus.FAILED,
                            message = "нет window",
                        ),
                    ),
                ),
            ),
            events = emptyList(),
            startedAtMs = 1,
            endedAtMs = 2,
            runId = "run-fail",
        )
        assertEquals(RunStatus.FAILED, report.status)
    }
}

package ru.gauttama.universaltester.scenario

import ru.gauttama.universaltester.assertion.AssertionKind
import ru.gauttama.universaltester.assertion.EventAssertionSpec

/**
 * Пример универсального сценария (не MSK Field).
 * Package подставляется профилем; здесь — калькулятор как образец.
 */
object SampleScenarios {

    fun smokeLaunchAndNavigate(
        targetPackage: String = "my.android.calc",
        activityName: String? = ".MainActivity",
    ): TestScenario = TestScenario(
        id = "smoke-launch-nav",
        name = "Smoke: launch + swipe + back/home",
        targetPackage = targetPackage,
        allowlistPackages = listOf(targetPackage),
        steps = listOf(
            ScenarioStep(
                id = "launch",
                type = StepType.LAUNCH_APP,
                packageName = targetPackage,
                activityName = activityName,
                label = "open_target",
                expect = listOf(
                    EventAssertionSpec(
                        kind = AssertionKind.EVENT_TYPE_PRESENT,
                        eventType = "window_state_changed",
                        minCount = 1,
                        afterStepId = "launch",
                        description = "После launch есть смена окна",
                    ),
                ),
            ),
            ScenarioStep(
                id = "swipe_up",
                type = StepType.SWIPE,
                fromX = 500,
                fromY = 1400,
                toX = 500,
                toY = 600,
                swipeDurationMs = 300,
                label = "swipe_up",
            ),
            ScenarioStep(
                id = "wait",
                type = StepType.WAIT,
                waitMs = 500,
            ),
            ScenarioStep(
                id = "back",
                type = StepType.PRESS_BACK,
                label = "back",
            ),
            ScenarioStep(
                id = "home",
                type = StepType.PRESS_HOME,
                label = "home",
            ),
        ),
        assertions = listOf(
            EventAssertionSpec(
                kind = AssertionKind.MIN_EVENT_COUNT,
                minCount = 1,
                description = "Сессия Observer не пустая",
            ),
            EventAssertionSpec(
                kind = AssertionKind.NO_HANG_OR_ERROR,
                maxLatencyMs = 30_000,
                description = "Нет error/hang маркеров",
            ),
            EventAssertionSpec(
                kind = AssertionKind.EVENT_TYPE_ABSENT,
                eventType = "session_error",
            ),
        ),
        maxDurationMs = 90_000L,
    )
}

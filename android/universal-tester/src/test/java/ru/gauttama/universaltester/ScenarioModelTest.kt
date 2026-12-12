package ru.gauttama.universaltester

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.gauttama.universaltester.scenario.SampleScenarios
import ru.gauttama.universaltester.scenario.ScenarioJson
import ru.gauttama.universaltester.scenario.ScenarioStep
import ru.gauttama.universaltester.scenario.StepType
import ru.gauttama.universaltester.scenario.TestScenario

class ScenarioModelTest {

    @Test
    fun `sample scenario round-trips json and has unique steps`() {
        val scenario = SampleScenarios.smokeLaunchAndNavigate()
        val encoded = ScenarioJson.encode(scenario)
        val decoded = ScenarioJson.decode(encoded)
        assertEquals(scenario.id, decoded.id)
        assertEquals(scenario.steps.size, decoded.steps.size)
        assertEquals(listOf(scenario.targetPackage), decoded.resolvedAllowlist())
        assertTrue(encoded.contains("LAUNCH_APP"))
        assertTrue(!encoded.contains("com.mts.msk.field"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `tap without coordinates rejected`() {
        ScenarioStep(id = "bad", type = StepType.TAP)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `duplicate step ids rejected`() {
        TestScenario(
            id = "x",
            name = "x",
            targetPackage = "a.b",
            steps = listOf(
                ScenarioStep(id = "s", type = StepType.WAIT, waitMs = 1),
                ScenarioStep(id = "s", type = StepType.WAIT, waitMs = 1),
            ),
        )
    }
}

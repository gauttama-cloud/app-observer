package ru.gauttama.appobserver.collector.accessibility

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.gauttama.appobserver.core.model.PassiveModePolicy
import java.io.File

/**
 * Регрессия: коллектор доступности остаётся пассивным (без жестов/performAction).
 */
class PassiveCollectorSourceTest {

    @Test
    fun `service and bridge sources have no control APIs`() {
        val root = File("src/main/java").canonicalFile
        assertTrue("expected $root", root.isDirectory)
        val hits = mutableListOf<String>()
        root.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .forEach { file ->
                for (token in PassiveModePolicy.findForbiddenTokens(file.readText())) {
                    hits += "${file.name}: $token"
                }
            }
        assertEquals(emptyList<String>(), hits)
    }

    @Test
    fun `accessibility xml does not request gesture or touch exploration`() {
        val xml = File("src/main/res/xml/observer_accessibility_config.xml").canonicalFile
        assertTrue(xml.isFile)
        val text = xml.readText()
        assertTrue("canRetrieveWindowContent expected", "canRetrieveWindowContent=\"true\"" in text)
        assertTrue("no canPerformGestures", "canPerformGestures" !in text)
        assertTrue("no canRequestFilterKeyEvents", "canRequestFilterKeyEvents" !in text)
        assertTrue("no canTakeScreenshot", "canTakeScreenshot" !in text)
        assertTrue("no touch exploration flag", "flagRequestTouchExplorationMode" !in text)
        assertTrue("no canRequestTouchExplorationMode", "canRequestTouchExplorationMode" !in text)
        assertTrue("no canControlMagnification", "canControlMagnification" !in text)
    }

    @Test
    fun `service sources have no GLOBAL_ACTION or gesture control`() {
        val root = File("src/main/java").canonicalFile
        val text = root.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .joinToString("\n") { it.readText() }
        assertTrue("GLOBAL_ACTION_ must not appear outside comments", 
            PassiveModePolicy.findForbiddenTokens(text).none { it == "GLOBAL_ACTION_" })
        assertTrue("dispatchGesture forbidden", "dispatchGesture(" !in text || 
            PassiveModePolicy.findForbiddenTokens(text).none { it == "dispatchGesture(" })
    }
}

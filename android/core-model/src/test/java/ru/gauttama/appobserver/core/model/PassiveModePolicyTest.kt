package ru.gauttama.appobserver.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class PassiveModePolicyTest {

    @Test
    fun `detects forbidden control APIs in sample source`() {
        val bad = """
            fun evil(node: Any) {
                node.performAction(16)
                dispatchGesture(null, null, null)
                performGlobalAction(GLOBAL_ACTION_BACK)
            }
        """.trimIndent()
        val hits = PassiveModePolicy.findForbiddenTokens(bad)
        assertTrue(hits.contains(".performAction("))
        assertTrue(hits.contains("dispatchGesture("))
        assertTrue(hits.contains("performGlobalAction("))
        assertTrue(hits.contains("GLOBAL_ACTION_"))
    }

    @Test
    fun `ignores comments mentioning forbidden APIs`() {
        val ok = """
            // never call .performAction( or dispatchGesture(
            fun listen() = Unit
        """.trimIndent()
        assertEquals(emptyList<String>(), PassiveModePolicy.findForbiddenTokens(ok))
    }

    @Test
    fun `collector modules stay passive`() {
        val roots = candidateCollectorRoots()
        assertTrue("collector source roots not found from ${File(".").canonicalFile}", roots.isNotEmpty())
        val hits = mutableListOf<String>()
        for (root in roots) {
            root.walkTopDown()
                .filter { it.isFile && it.extension == "kt" }
                .forEach { file ->
                    val found = PassiveModePolicy.findForbiddenTokens(file.readText())
                    for (token in found) {
                        hits += "${file.path}: $token"
                    }
                }
        }
        assertEquals("Passive collectors must not control the device: $hits", emptyList<String>(), hits)
    }

    private fun candidateCollectorRoots(): List<File> {
        val cwd = File(".").canonicalFile
        val parent = cwd.parentFile
        val names = listOf("collector-accessibility", "collector-voice", "collector-screen")
        return names.mapNotNull { name ->
            listOf(
                File(cwd, "$name/src/main/java"),
                File(parent, "$name/src/main/java"),
                File(cwd, "../$name/src/main/java"),
            ).map { it.canonicalFile }.firstOrNull { it.isDirectory }
        }.distinct()
    }
}

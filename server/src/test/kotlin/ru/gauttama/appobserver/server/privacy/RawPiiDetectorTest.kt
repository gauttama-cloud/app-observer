package ru.gauttama.appobserver.server.privacy

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RawPiiDetectorTest {

    @Test
    fun `detects raw digits and email`() {
        assertTrue(RawPiiDetector.hasRawPii("код 42"))
        assertTrue(RawPiiDetector.hasRawPii("user@example.com"))
        assertTrue(RawPiiDetector.findRawPii("user@example.com").any { it.type == RawPiiDetector.FindingType.EMAIL })
    }

    @Test
    fun `clean masked text has no raw pii`() {
        val masked = ServerPiiMasker.maskText("user@example.com код 42 +7 916 123-45-67")!!
        assertFalse(RawPiiDetector.hasRawPii(masked), "unexpected raw pii in: $masked")
    }
}

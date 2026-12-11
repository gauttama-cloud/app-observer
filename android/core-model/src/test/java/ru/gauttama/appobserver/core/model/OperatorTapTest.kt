package ru.gauttama.appobserver.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OperatorTapTest {

    @Test
    fun `action kind maps click and long click only`() {
        assertEquals(OperatorTap.KIND_CLICK, OperatorTap.actionKindForA11y("view_clicked"))
        assertEquals(
            OperatorTap.KIND_LONG_CLICK,
            OperatorTap.actionKindForA11y("view_long_clicked"),
        )
        assertNull(OperatorTap.actionKindForA11y("view_scrolled"))
        assertNull(OperatorTap.actionKindForA11y("window_content_changed"))
    }

    @Test
    fun `bounds size is non-negative`() {
        val b = OperatorTap.Bounds(10, 20, 110, 70)
        assertEquals(100, b.width)
        assertEquals(50, b.height)
        val inverted = OperatorTap.Bounds(5, 5, 1, 1)
        assertEquals(0, inverted.width)
        assertEquals(0, inverted.height)
    }

    @Test
    fun `tap payload contract has no text fields`() {
        val payload =
            """{"actionKind":"click","packageName":"com.app","screenClass":"Main","elementClass":"Button","viewId":"com.app:id/ok","boundsLeft":1,"boundsTop":2,"boundsRight":3,"boundsBottom":4,"fingerXYAvailable":false}"""
        assertFalse(payload.contains("\"text\""))
        assertFalse(payload.contains("transcript"))
        assertFalse(payload.contains("contentDescription"))
        assertTrue(payload.contains("\"fingerXYAvailable\":false"))
        assertTrue(payload.contains("boundsLeft"))
    }
}

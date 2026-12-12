package ru.gauttama.appobserver.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FrameRedactLogicTest {

    @Test
    fun `textContainsDigit detects unicode digits`() {
        assertTrue(FrameRedactLogic.textContainsDigit("01:30"))
        assertTrue(FrameRedactLogic.textContainsDigit("код 7"))
        assertFalse(FrameRedactLogic.textContainsDigit("Старт"))
        assertFalse(FrameRedactLogic.textContainsDigit(null))
        assertFalse(FrameRedactLogic.textContainsDigit(""))
    }

    @Test
    fun `shouldRedactNode for any digit text regardless of size`() {
        val tiny = FrameRedactLogic.TextNode(
            text = "1",
            contentDescription = null,
            bounds = FrameRedactLogic.Bounds(10, 10, 14, 18),
        )
        val timer = FrameRedactLogic.TextNode(
            text = "01",
            contentDescription = null,
            bounds = FrameRedactLogic.Bounds(100, 400, 220, 560),
        )
        val label = FrameRedactLogic.TextNode(
            text = "Таймер",
            contentDescription = null,
            bounds = FrameRedactLogic.Bounds(20, 20, 200, 60),
        )
        assertTrue(FrameRedactLogic.shouldRedactNode(tiny))
        assertTrue(FrameRedactLogic.shouldRedactNode(timer))
        assertFalse(FrameRedactLogic.shouldRedactNode(label))
    }

    @Test
    fun `shouldRedactNode for password fields without digits`() {
        val pwd = FrameRedactLogic.TextNode(
            text = "",
            contentDescription = null,
            hint = "Password",
            isPassword = true,
            bounds = FrameRedactLogic.Bounds(0, 0, 100, 40),
        )
        assertTrue(FrameRedactLogic.shouldRedactNode(pwd))
    }

    @Test
    fun `collectRedactBounds pads and drops fullscreen containers`() {
        val nodes = listOf(
            FrameRedactLogic.TextNode(
                text = "30",
                contentDescription = null,
                bounds = FrameRedactLogic.Bounds(50, 50, 90, 100),
            ),
            FrameRedactLogic.TextNode(
                text = "1234",
                contentDescription = null,
                bounds = FrameRedactLogic.Bounds(0, 0, 1000, 2000), // ~fullscreen
            ),
        )
        val out = FrameRedactLogic.collectRedactBounds(
            nodes = nodes,
            frameWidth = 1000,
            frameHeight = 2000,
            padPx = 4,
            maxAreaFraction = 0.45,
        )
        assertEquals(1, out.size)
        assertEquals(46, out[0].left)
        assertEquals(46, out[0].top)
        assertEquals(94, out[0].right)
        assertEquals(104, out[0].bottom)
    }

    @Test
    fun `markHighContrastTextTiles catches large digit-like glyph`() {
        // Синтетический «01»: светлый фон + тёмные вертикальные полосы (толстые штрихи).
        val w = 64
        val h = 64
        val bg = 0xFFFFFFFF.toInt()
        val ink = 0xFF111111.toInt()
        val pixels = IntArray(w * h) { bg }
        // Две толстые вертикальные «цифры».
        for (y in 8 until 56) {
            for (x in 12 until 22) pixels[y * w + x] = ink
            for (x in 40 until 50) pixels[y * w + x] = ink
        }
        val mark = BooleanArray(pixels.size)
        val tiles = FrameRedactLogic.markHighContrastTextTiles(
            pixels = pixels,
            width = w,
            height = h,
            tile = 16,
            edgeThreshold = 20,
            minEdgeFraction = 0.05f,
            mark = mark,
        )
        assertTrue("expected marked tiles, got $tiles", tiles >= 1)
        assertTrue(mark.any { it })
    }

    @Test
    fun `markStrokePixels bidirectional light on dark`() {
        val w = 32
        val h = 32
        val bg = 0xFF101010.toInt()
        val ink = 0xFFF0F0F0.toInt()
        val pixels = IntArray(w * h) { bg }
        for (y in 10 until 22) {
            for (x in 10 until 22) pixels[y * w + x] = ink
        }
        val mark = BooleanArray(pixels.size)
        FrameRedactLogic.markStrokePixels(pixels, w, h, mark, contrast = 30)
        assertTrue(mark.any { it })
    }

    @Test
    fun `dilate and fill gray covers stroke neighborhood`() {
        val w = 16
        val h = 16
        val pixels = IntArray(w * h) { 0xFFFFFFFF.toInt() }
        val mark = BooleanArray(pixels.size)
        mark[8 * w + 8] = true
        val dilated = FrameRedactLogic.dilateMarks(mark, w, h, radius = 2)
        assertTrue(dilated[8 * w + 8])
        assertTrue(dilated[6 * w + 6])
        FrameRedactLogic.fillMarkedGray(pixels, dilated, gray = 0xFF666666.toInt())
        assertEquals(0xFF666666.toInt(), pixels[8 * w + 8])
    }

    @Test
    fun `scaleBounds maps screen coords to capture size`() {
        val src = listOf(FrameRedactLogic.Bounds(100, 200, 300, 400))
        val out = FrameRedactLogic.scaleBounds(
            bounds = src,
            srcWidth = 1000,
            srcHeight = 2000,
            dstWidth = 500,
            dstHeight = 1000,
        )
        assertEquals(1, out.size)
        assertEquals(50, out[0].left)
        assertEquals(100, out[0].top)
        assertEquals(150, out[0].right)
        assertEquals(200, out[0].bottom)
    }
}

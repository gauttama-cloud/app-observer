package ru.gauttama.appobserver.core.model

/**
 * Универсальная логика redact-прямоугольников для кадров (без Android SDK).
 *
 * Правило: любой текстовый узел a11y, в тексте которого есть хотя бы одна цифра
 * (или password/sensitive), даёт bounds для чёрной заливки **до** даунскейла —
 * независимо от размера шрифта и приложения.
 */
object FrameRedactLogic {

    data class Bounds(
        val left: Int,
        val top: Int,
        val right: Int,
        val bottom: Int,
    ) {
        fun isValid(): Boolean = right > left && bottom > top

        fun padded(pad: Int, maxW: Int = Int.MAX_VALUE, maxH: Int = Int.MAX_VALUE): Bounds {
            val p = pad.coerceAtLeast(0)
            return Bounds(
                left = (left - p).coerceAtLeast(0),
                top = (top - p).coerceAtLeast(0),
                right = (right + p).coerceAtMost(maxW),
                bottom = (bottom + p).coerceAtMost(maxH),
            )
        }

        fun area(): Long = (right - left).toLong() * (bottom - top).toLong()
    }

    data class TextNode(
        val text: String?,
        val contentDescription: String?,
        val hint: String? = null,
        val isPassword: Boolean = false,
        val bounds: Bounds,
    )

    /** Текст узла содержит цифру (Unicode digit). */
    fun textContainsDigit(value: String?): Boolean =
        !value.isNullOrEmpty() && value.any { it.isDigit() }

    fun shouldRedactNode(node: TextNode): Boolean {
        if (!node.bounds.isValid()) return false
        if (node.isPassword) return true
        if (PasswordMasker.isPasswordField(false, node.hint) ||
            PasswordMasker.isPasswordField(false, node.text) ||
            PasswordMasker.isPasswordField(false, node.contentDescription)
        ) {
            return true
        }
        return textContainsDigit(node.text) ||
            textContainsDigit(node.contentDescription) ||
            textContainsDigit(node.hint)
    }

    /**
     * Собирает redact-bounds из a11y-узлов.
     * [padPx] — запас вокруг bounds (крупные цифры таймера часто чуть выходят за hit-rect).
     * Отбрасывает гигантские почти-fullscreen узлы (> [maxAreaFraction] площади кадра),
     * чтобы не закрасить весь экран одним контейнером.
     */
    fun collectRedactBounds(
        nodes: List<TextNode>,
        frameWidth: Int,
        frameHeight: Int,
        padPx: Int = 4,
        maxAreaFraction: Double = 0.45,
    ): List<Bounds> {
        if (frameWidth <= 0 || frameHeight <= 0) return emptyList()
        val frameArea = frameWidth.toLong() * frameHeight.toLong()
        val maxArea = (frameArea * maxAreaFraction).toLong().coerceAtLeast(1L)
        return nodes
            .asSequence()
            .filter(::shouldRedactNode)
            .map { it.bounds.padded(padPx, frameWidth, frameHeight) }
            .filter { it.isValid() && it.area() <= maxArea }
            .distinct()
            .toList()
    }

    /**
     * Запасной pass по пикселям (ARGB int[]): помечает тайлы с высокой плотностью
     * градиентных «штрихов» — типично крупные цифры/текст, у которых толстые штрихи
     * не ловятся старым 3×3 dark-blob detector.
     *
     * @return число помеченных тайлов (для тестов).
     */
    fun markHighContrastTextTiles(
        pixels: IntArray,
        width: Int,
        height: Int,
        tile: Int = 16,
        edgeThreshold: Int = 28,
        minEdgeFraction: Float = 0.08f,
        mark: BooleanArray = BooleanArray(pixels.size),
    ): Int {
        require(pixels.size == width * height)
        require(mark.size == pixels.size)
        require(tile >= 4)
        var markedTiles = 0
        var ty = 0
        while (ty < height) {
            val by = (ty + tile).coerceAtMost(height)
            var tx = 0
            while (tx < width) {
                val bx = (tx + tile).coerceAtMost(width)
                var edges = 0
                var samples = 0
                for (y in ty until by) {
                    val row = y * width
                    for (x in tx until bx) {
                        samples++
                        val c = luminance(pixels[row + x])
                        val right = if (x + 1 < width) luminance(pixels[row + x + 1]) else c
                        val down = if (y + 1 < height) luminance(pixels[row + width + x]) else c
                        if (kotlin.math.abs(c - right) >= edgeThreshold ||
                            kotlin.math.abs(c - down) >= edgeThreshold
                        ) {
                            edges++
                        }
                    }
                }
                val frac = if (samples == 0) 0f else edges.toFloat() / samples.toFloat()
                if (frac >= minEdgeFraction) {
                    markedTiles++
                    for (y in ty until by) {
                        val row = y * width
                        for (x in tx until bx) {
                            mark[row + x] = true
                        }
                    }
                }
                tx = bx
            }
            ty = by
        }
        return markedTiles
    }

    /** Классический dark-stroke detector + bidirectional (светлые цифры на тёмном). */
    fun markStrokePixels(
        pixels: IntArray,
        width: Int,
        height: Int,
        mark: BooleanArray,
        contrast: Int = 36,
    ) {
        require(pixels.size == width * height)
        require(mark.size == pixels.size)
        for (y in 1 until height - 1) {
            for (x in 1 until width - 1) {
                val i = y * width + x
                val c = luminance(pixels[i])
                var sum = 0
                for (dy in -1..1) {
                    for (dx in -1..1) {
                        if (dx == 0 && dy == 0) continue
                        sum += luminance(pixels[(y + dy) * width + (x + dx)])
                    }
                }
                val avg = sum / 8
                // Тёмный штрих на светлом ИЛИ светлый штрих на тёмном.
                if ((avg - c >= contrast && c < 160) || (c - avg >= contrast && c > 80)) {
                    mark[i] = true
                }
            }
        }
    }

    fun dilateMarks(
        mark: BooleanArray,
        width: Int,
        height: Int,
        radius: Int = 2,
    ): BooleanArray {
        if (radius <= 0) return mark
        val out = BooleanArray(mark.size)
        for (y in 0 until height) {
            for (x in 0 until width) {
                if (!mark[y * width + x]) continue
                val y0 = (y - radius).coerceAtLeast(0)
                val y1 = (y + radius + 1).coerceAtMost(height)
                val x0 = (x - radius).coerceAtLeast(0)
                val x1 = (x + radius + 1).coerceAtMost(width)
                for (yy in y0 until y1) {
                    val row = yy * width
                    for (xx in x0 until x1) {
                        out[row + xx] = true
                    }
                }
            }
        }
        return out
    }

    fun fillMarkedGray(pixels: IntArray, mark: BooleanArray, gray: Int = 0xFF666666.toInt()) {
        require(pixels.size == mark.size)
        for (i in pixels.indices) {
            if (mark[i]) pixels[i] = gray
        }
    }

    /** Масштаб bounds с экрана на разрешение VirtualDisplay/Bitmap. */
    fun scaleBounds(
        bounds: List<Bounds>,
        srcWidth: Int,
        srcHeight: Int,
        dstWidth: Int,
        dstHeight: Int,
    ): List<Bounds> {
        if (srcWidth <= 0 || srcHeight <= 0 || dstWidth <= 0 || dstHeight <= 0) return emptyList()
        if (srcWidth == dstWidth && srcHeight == dstHeight) return bounds
        val sx = dstWidth.toFloat() / srcWidth.toFloat()
        val sy = dstHeight.toFloat() / srcHeight.toFloat()
        return bounds.map { b ->
            Bounds(
                left = (b.left * sx).toInt().coerceIn(0, dstWidth),
                top = (b.top * sy).toInt().coerceIn(0, dstHeight),
                right = (b.right * sx).toInt().coerceIn(0, dstWidth),
                bottom = (b.bottom * sy).toInt().coerceIn(0, dstHeight),
            ).let { scaled ->
                if (scaled.isValid()) scaled else b
            }
        }.filter { it.isValid() }
    }

    fun luminance(c: Int): Int {
        val r = (c ushr 16) and 0xff
        val g = (c ushr 8) and 0xff
        val b = c and 0xff
        return (r * 3 + g * 4 + b) / 8
    }
}

package ru.gauttama.appobserver.collector.screen

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import ru.gauttama.appobserver.core.model.FrameRedactLogic
import ru.gauttama.appobserver.core.model.MaskedFramePolicy
import java.io.ByteArrayOutputStream

/**
 * Маскирование кадра на устройстве **до** выгрузки.
 *
 * Порядок (важен для ПДн):
 * 1) на **полном** разрешении захвата — чёрные redact-прямоугольники
 *    (password + любые a11y-тексты с цифрами) и усиленный digit/text pass;
 * 2) даунскейл до [MaskedFramePolicy.maxWidthPx];
 * 3) лёгкая пикселизация (добивка мелкого текста) + JPEG/WebP.
 *
 * OCR не используем. Наблюдатель ничего не нажимает — только обработка Bitmap.
 */
object FramePixelMasker {

    data class RedactRect(val left: Int, val top: Int, val right: Int, val bottom: Int) {
        fun toLogic(): FrameRedactLogic.Bounds = FrameRedactLogic.Bounds(left, top, right, bottom)

        companion object {
            fun fromLogic(b: FrameRedactLogic.Bounds) = RedactRect(b.left, b.top, b.right, b.bottom)
        }
    }

    fun maskToJpeg(
        source: Bitmap,
        policy: MaskedFramePolicy = MaskedFramePolicy.DEFAULT,
        redact: List<RedactRect> = emptyList(),
        /** false = отладка: без redact/digit/pixelate (только даунскейл+сжатие). */
        applyMasking: Boolean = true,
    ): MaskedJpeg {
        // 1) Маска на полном разрешении (копия, исходник не портим).
        val full = source.copy(Bitmap.Config.ARGB_8888, true)
        if (applyMasking && policy.redactPasswordBounds && redact.isNotEmpty()) {
            val canvas = Canvas(full)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }
            for (r in redact) {
                if (r.right <= r.left || r.bottom <= r.top) continue
                canvas.drawRect(Rect(r.left, r.top, r.right, r.bottom), paint)
            }
        }
        if (applyMasking && policy.redactDigitLikeRegions) {
            redactDigitLikeInPlace(full)
        }

        // 2) Даунскейл уже после маски (или без неё в debug).
        val scaled = scaleDown(full, policy.maxWidthPx)
        if (scaled !== full) {
            full.recycle()
        }
        val working = if (scaled.isMutable) scaled else scaled.copy(Bitmap.Config.ARGB_8888, true).also {
            if (it !== scaled) scaled.recycle()
        }

        // 3) Пикселизация + сжатие (пикселизация только при активной маске).
        if (applyMasking) {
            pixelateInPlace(working, policy.pixelateBlockPx)
        }
        val out = ByteArrayOutputStream()
        val useWebp = policy.preferWebp
        val ok = if (useWebp) {
            working.compress(Bitmap.CompressFormat.WEBP, policy.webpQuality, out)
        } else {
            working.compress(Bitmap.CompressFormat.JPEG, policy.jpegQuality, out)
        }
        if (!ok && useWebp) {
            out.reset()
            working.compress(Bitmap.CompressFormat.JPEG, policy.jpegQuality, out)
        }
        val mime = if (useWebp && out.size() > 0) "image/webp" else "image/jpeg"
        val result = MaskedJpeg(
            bytes = out.toByteArray(),
            width = working.width,
            height = working.height,
            pixelateBlock = if (applyMasking) policy.pixelateBlockPx else 0,
            mime = mime,
            masked = applyMasking,
        )
        if (working !== source) working.recycle()
        return result
    }

    /**
     * Усиленный pass без OCR:
     * - bidirectional stroke detector (тёмные и светлые штрихи, в т.ч. толстые цифры таймера);
     * - тайлы с высокой плотностью рёбер (крупный текст) → заливка серым.
     */
    fun redactDigitLikeInPlace(bitmap: Bitmap) {
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        val mark = BooleanArray(pixels.size)
        FrameRedactLogic.markStrokePixels(pixels, w, h, mark, contrast = 36)
        // Крупные глифы: edge-density тайлы (толстые штрихи с плоским центром).
        FrameRedactLogic.markHighContrastTextTiles(
            pixels = pixels,
            width = w,
            height = h,
            tile = 16,
            edgeThreshold = 28,
            minEdgeFraction = 0.07f,
            mark = mark,
        )
        val dilated = FrameRedactLogic.dilateMarks(mark, w, h, radius = 3)
        FrameRedactLogic.fillMarkedGray(pixels, dilated, gray = Color.rgb(0x66, 0x66, 0x66))
        bitmap.setPixels(pixels, 0, w, 0, 0, w, h)
    }

    fun pixelateArgb(
        pixels: IntArray,
        width: Int,
        height: Int,
        block: Int,
    ) {
        require(pixels.size == width * height)
        require(block >= 1)
        var y = 0
        while (y < height) {
            var x = 0
            val by = (y + block).coerceAtMost(height)
            while (x < width) {
                val bx = (x + block).coerceAtMost(width)
                var r = 0L
                var g = 0L
                var b = 0L
                var a = 0L
                var n = 0
                for (yy in y until by) {
                    val row = yy * width
                    for (xx in x until bx) {
                        val c = pixels[row + xx]
                        a += (c ushr 24) and 0xff
                        r += (c ushr 16) and 0xff
                        g += (c ushr 8) and 0xff
                        b += c and 0xff
                        n++
                    }
                }
                if (n > 0) {
                    val avg =
                        ((a / n).toInt() shl 24) or
                            ((r / n).toInt() shl 16) or
                            ((g / n).toInt() shl 8) or
                            (b / n).toInt()
                    for (yy in y until by) {
                        val row = yy * width
                        for (xx in x until bx) {
                            pixels[row + xx] = avg
                        }
                    }
                }
                x = bx
            }
            y = by
        }
    }

    /** Average-hash 8×8 для skip-near-duplicate. */
    fun averageHash64(bitmap: Bitmap): Long {
        val tiny = Bitmap.createScaledBitmap(bitmap, 8, 8, true)
        var sum = 0L
        val lum = IntArray(64)
        for (y in 0 until 8) {
            for (x in 0 until 8) {
                val v = FrameRedactLogic.luminance(tiny.getPixel(x, y))
                lum[y * 8 + x] = v
                sum += v
            }
        }
        if (tiny !== bitmap) tiny.recycle()
        val avg = (sum / 64).toInt()
        var bits = 0L
        for (i in lum.indices) {
            if (lum[i] >= avg) bits = bits or (1L shl i)
        }
        return bits
    }

    fun hamming64(a: Long, b: Long): Int = java.lang.Long.bitCount(a xor b)

    private fun pixelateInPlace(bitmap: Bitmap, block: Int) {
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        pixelateArgb(pixels, w, h, block)
        bitmap.setPixels(pixels, 0, w, 0, 0, w, h)
    }

    private fun scaleDown(source: Bitmap, maxWidth: Int): Bitmap {
        if (source.width <= maxWidth) return source
        val ratio = maxWidth.toFloat() / source.width.toFloat()
        val h = (source.height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(source, maxWidth, h, true)
    }

    data class MaskedJpeg(
        val bytes: ByteArray,
        val width: Int,
        val height: Int,
        val pixelateBlock: Int,
        val mime: String,
        val masked: Boolean = true,
    )
}

package ru.gauttama.appobserver.collector.screen

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import ru.gauttama.appobserver.core.model.MaskedFramePolicy
import java.io.ByteArrayOutputStream

/**
 * Маскирование кадра на устройстве **до** выгрузки.
 *
 * Порядок (важен для ПДн):
 * 1) на **полном** разрешении захвата — чёрные redact-прямоугольники (password/sensitive bounds)
 *    и опциональный digit-like pass;
 * 2) даунскейл до [MaskedFramePolicy.maxWidthPx];
 * 3) лёгкая пикселизация (добивка мелкого текста) + JPEG/WebP.
 *
 * OCR не используем. Наблюдатель ничего не нажимает — только обработка Bitmap.
 */
object FramePixelMasker {

    data class RedactRect(val left: Int, val top: Int, val right: Int, val bottom: Int)

    fun maskToJpeg(
        source: Bitmap,
        policy: MaskedFramePolicy = MaskedFramePolicy.DEFAULT,
        redact: List<RedactRect> = emptyList(),
    ): MaskedJpeg {
        // 1) Маска на полном разрешении (копия, исходник не портим).
        val full = source.copy(Bitmap.Config.ARGB_8888, true)
        if (policy.redactPasswordBounds && redact.isNotEmpty()) {
            val canvas = Canvas(full)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }
            for (r in redact) {
                canvas.drawRect(Rect(r.left, r.top, r.right, r.bottom), paint)
            }
        }
        if (policy.redactDigitLikeRegions) {
            redactDigitLikeInPlace(full)
        }

        // 2) Даунскейл уже после маски.
        val scaled = scaleDown(full, policy.maxWidthPx)
        if (scaled !== full) {
            full.recycle()
        }
        val working = if (scaled.isMutable) scaled else scaled.copy(Bitmap.Config.ARGB_8888, true).also {
            if (it !== scaled) scaled.recycle()
        }

        // 3) Пикселизация + сжатие.
        pixelateInPlace(working, policy.pixelateBlockPx)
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
            pixelateBlock = policy.pixelateBlockPx,
            mime = mime,
        )
        if (working !== source) working.recycle()
        return result
    }

    /**
     * Грубый pass без OCR: небольшие высококонтрастные «чернильные» пятна
     * (часто цифры/иконки текста) заливаются средне-серым на полном разрешении.
     */
    fun redactDigitLikeInPlace(bitmap: Bitmap) {
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        // Локальный контраст 3×3: если центр сильно темнее соседей — кандидаты «штриха».
        val mark = BooleanArray(pixels.size)
        for (y in 1 until h - 1) {
            for (x in 1 until w - 1) {
                val i = y * w + x
                val c = luminance(pixels[i])
                var sum = 0
                for (dy in -1..1) {
                    for (dx in -1..1) {
                        if (dx == 0 && dy == 0) continue
                        sum += luminance(pixels[(y + dy) * w + (x + dx)])
                    }
                }
                val avg = sum / 8
                if (avg - c >= 48 && c < 140) {
                    mark[i] = true
                }
            }
        }
        // Расширяем метки и заливаем блоками 4×4 — цифры пропадают, layout остаётся.
        val gray = Color.rgb(0x66, 0x66, 0x66)
        for (y in 0 until h) {
            for (x in 0 until w) {
                if (!mark[y * w + x]) continue
                val y0 = (y - 1).coerceAtLeast(0)
                val y1 = (y + 2).coerceAtMost(h)
                val x0 = (x - 1).coerceAtLeast(0)
                val x1 = (x + 2).coerceAtMost(w)
                for (yy in y0 until y1) {
                    val row = yy * w
                    for (xx in x0 until x1) {
                        pixels[row + xx] = gray
                    }
                }
            }
        }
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
                val v = luminance(tiny.getPixel(x, y))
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

    private fun luminance(c: Int): Int {
        val r = (c ushr 16) and 0xff
        val g = (c ushr 8) and 0xff
        val b = c and 0xff
        return (r * 3 + g * 4 + b) / 8
    }

    data class MaskedJpeg(
        val bytes: ByteArray,
        val width: Int,
        val height: Int,
        val pixelateBlock: Int,
        val mime: String,
    )
}

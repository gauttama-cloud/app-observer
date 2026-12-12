package ru.gauttama.appobserver.collector.screen

import android.content.Context
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.os.Handler
import android.os.HandlerThread
import android.util.DisplayMetrics
import android.util.Log
import android.view.WindowManager
import ru.gauttama.appobserver.core.model.FrameRedactLogic
import ru.gauttama.appobserver.core.model.LocalMaskingGate
import ru.gauttama.appobserver.core.model.MaskedFrame
import ru.gauttama.appobserver.core.model.MaskedFramePolicy
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Пассивный захват кадров через MediaProjection → VirtualDisplay → ImageReader.
 * Основной режим — по событиям (смена окна / жест) + потолок [MaskedFramePolicy.maxFps].
 * Маска ПДн накладывается до даунскейла внутри [FramePixelMasker].
 * Bounds из a11y — экранные координаты; масштабируются к VirtualDisplay.
 */
class MaskedScreenCapture(
    private val context: Context,
    private val policy: MaskedFramePolicy = MaskedFramePolicy.DEFAULT,
) {
    private val running = AtomicBoolean(false)
    private val lastCaptureAt = AtomicLong(0L)
    private val seq = AtomicLong(0L)
    private val forceNext = AtomicBoolean(false)

    @Volatile private var projection: MediaProjection? = null
    @Volatile private var virtualDisplay: VirtualDisplay? = null
    @Volatile private var imageReader: ImageReader? = null
    @Volatile private var thread: HandlerThread? = null
    @Volatile private var handler: Handler? = null
    @Volatile private var sessionId: String? = null
    @Volatile private var packageName: String? = null
    @Volatile private var screenClass: String? = null
    @Volatile private var redact: List<FramePixelMasker.RedactRect> = emptyList()
    @Volatile private var onFrame: ((MaskedFrame) -> Unit)? = null
    @Volatile private var lastHash: Long? = null
    @Volatile private var captureWidth: Int = 0
    @Volatile private var captureHeight: Int = 0
    @Volatile private var screenWidth: Int = 0
    @Volatile private var screenHeight: Int = 0

    fun isRunning(): Boolean = running.get()

    fun start(
        mediaProjection: MediaProjection,
        sessionId: String,
        onFrame: (MaskedFrame) -> Unit,
    ) {
        stop()
        this.sessionId = sessionId
        this.onFrame = onFrame
        this.projection = mediaProjection
        lastHash = null
        val metrics = displayMetrics()
        screenWidth = metrics.widthPixels
        screenHeight = metrics.heightPixels
        // VirtualDisplay держим умеренным: не полный 1080p, но выше финального maxWidth —
        // маска ПДн идёт на этом разрешении до даунскейла в masker.
        val width = metrics.widthPixels.coerceAtMost((policy.maxWidthPx * 2).coerceAtLeast(720))
        val height = (metrics.heightPixels * (width.toFloat() / metrics.widthPixels)).toInt().coerceAtLeast(1)
        captureWidth = width
        captureHeight = height
        val density = metrics.densityDpi

        val ht = HandlerThread("masked-screen-capture").also { it.start() }
        thread = ht
        handler = Handler(ht.looper)

        // Android 14+: callback must be registered before createVirtualDisplay().
        mediaProjection.registerCallback(
            object : MediaProjection.Callback() {
                override fun onStop() {
                    Log.i(TAG, "MediaProjection stopped by system")
                    stop()
                }
            },
            handler,
        )

        val reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
        imageReader = reader
        reader.setOnImageAvailableListener({ r -> drainFrame(r) }, handler)

        virtualDisplay = mediaProjection.createVirtualDisplay(
            "app-observer-masked",
            width,
            height,
            density,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader.surface,
            null,
            handler,
        )
        running.set(true)
        Log.i(TAG, "MaskedScreenCapture started ${width}x$height session=$sessionId")
    }

    fun updateContext(
        packageName: String?,
        screenClass: String?,
        redactBounds: List<FramePixelMasker.RedactRect> = emptyList(),
    ) {
        this.packageName = packageName
        this.screenClass = screenClass
        this.redact = redactBounds
    }

    /** Запросить кадр из‑за смены окна (если политика разрешает). */
    fun requestCaptureOnWindowChange() {
        if (policy.captureOnWindowChange) forceNext.set(true)
    }

    /** Запросить кадр из‑за жеста оператора. */
    fun requestCaptureOnGesture() {
        if (policy.captureOnGesture) forceNext.set(true)
    }

    fun stop() {
        running.set(false)
        forceNext.set(false)
        runCatching { virtualDisplay?.release() }
        runCatching { imageReader?.close() }
        virtualDisplay = null
        imageReader = null
        projection = null
        onFrame = null
        sessionId = null
        lastHash = null
        thread?.quitSafely()
        thread = null
        handler = null
    }

    private fun drainFrame(reader: ImageReader) {
        if (!running.get()) return
        val now = System.currentTimeMillis()
        val forced = forceNext.getAndSet(false)
        val prev = lastCaptureAt.get()
        if (!forced && now - prev < policy.minIntervalMs) {
            runCatching { reader.acquireLatestImage()?.close() }
            return
        }
        // Даже для forced — не чаще ~200 мс, защита от шторма событий.
        if (now - prev < 200L) {
            if (forced) forceNext.set(true)
            runCatching { reader.acquireLatestImage()?.close() }
            return
        }
        if (!lastCaptureAt.compareAndSet(prev, now) && now - lastCaptureAt.get() < 200L) {
            runCatching { reader.acquireLatestImage()?.close() }
            return
        }

        var image: Image? = null
        try {
            image = reader.acquireLatestImage() ?: return
            val bitmap = imageToBitmap(image) ?: return
            if (policy.skipNearDuplicate) {
                val hash = FramePixelMasker.averageHash64(bitmap)
                val prevHash = lastHash
                if (prevHash != null &&
                    FramePixelMasker.hamming64(prevHash, hash) <= policy.nearDuplicateHammingMax &&
                    !forced
                ) {
                    if (!bitmap.isRecycled) bitmap.recycle()
                    return
                }
                // Для forced тоже обновляем hash, но не скипаем.
                lastHash = hash
            }
            val applyMasking = LocalMaskingGate.isMaskingActive()
            val scaledRedact = if (applyMasking) scaleRedactToCapture(redact) else emptyList()
            val masked = FramePixelMasker.maskToJpeg(
                source = bitmap,
                policy = policy,
                redact = scaledRedact,
                applyMasking = applyMasking,
            )
            if (!bitmap.isRecycled) bitmap.recycle()
            val sid = sessionId ?: return
            val frame = MaskedFrame(
                id = "frm-${UUID.randomUUID()}",
                sessionId = sid,
                timestampMs = now,
                seq = seq.incrementAndGet(),
                width = masked.width,
                height = masked.height,
                mime = masked.mime,
                masked = masked.masked,
                pixelateBlock = masked.pixelateBlock,
                packageName = packageName,
                screenClass = screenClass,
                bytes = masked.bytes,
            )
            onFrame?.invoke(frame)
        } catch (t: Throwable) {
            Log.w(TAG, "frame capture failed: ${t.message}")
        } finally {
            runCatching { image?.close() }
        }
    }

    private fun imageToBitmap(image: Image): Bitmap? {
        val plane = image.planes.firstOrNull() ?: return null
        val buffer = plane.buffer
        val pixelStride = plane.pixelStride
        val rowStride = plane.rowStride
        val rowPadding = rowStride - pixelStride * image.width
        val bitmap = Bitmap.createBitmap(
            image.width + rowPadding / pixelStride,
            image.height,
            Bitmap.Config.ARGB_8888,
        )
        bitmap.copyPixelsFromBuffer(buffer)
        return if (rowPadding == 0) {
            bitmap
        } else {
            val cropped = Bitmap.createBitmap(bitmap, 0, 0, image.width, image.height)
            if (cropped !== bitmap) bitmap.recycle()
            cropped
        }
    }

    private fun scaleRedactToCapture(
        screenBounds: List<FramePixelMasker.RedactRect>,
    ): List<FramePixelMasker.RedactRect> {
        if (screenBounds.isEmpty()) return emptyList()
        val sw = screenWidth
        val sh = screenHeight
        val cw = captureWidth
        val ch = captureHeight
        if (sw <= 0 || sh <= 0 || cw <= 0 || ch <= 0) return screenBounds
        if (sw == cw && sh == ch) return screenBounds
        return FrameRedactLogic.scaleBounds(
            bounds = screenBounds.map { it.toLogic() },
            srcWidth = sw,
            srcHeight = sh,
            dstWidth = cw,
            dstHeight = ch,
        ).map { FramePixelMasker.RedactRect.fromLogic(it) }
    }

    private fun displayMetrics(): DisplayMetrics {
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        wm.defaultDisplay.getRealMetrics(metrics)
        return metrics
    }

    companion object {
        private const val TAG = "MaskedScreenCapture"
    }
}

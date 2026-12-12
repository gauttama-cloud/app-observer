package ru.gauttama.appobserver.collector.screen

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.util.Log
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import ru.gauttama.appobserver.core.model.EventSource
import ru.gauttama.appobserver.core.model.MaskedFrame
import ru.gauttama.appobserver.core.model.MaskedFramePolicy
import ru.gauttama.appobserver.core.model.ObserverEvent

/**
 * Opt-in захват экрана (по умолчанию выкл): MediaProjection + [MaskedScreenCapture].
 * Наблюдатель пассивен — только VirtualDisplay, без тапов.
 * Кадры маскируются на устройстве до выгрузки (см. [FramePixelMasker]).
 */
class MediaProjectionStub(
    context: Context,
    private val policy: MaskedFramePolicy = MaskedFramePolicy.DEFAULT,
) {
    private val appContext = context.applicationContext
    private val manager =
        appContext.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
    private val capture = MaskedScreenCapture(appContext, policy)

    @Volatile
    private var projection: MediaProjection? = null

    @Volatile
    private var onFrame: ((MaskedFrame) -> Unit)? = null

    fun createScreenCaptureIntent(): Intent = manager.createScreenCaptureIntent()

    fun setFrameListener(listener: ((MaskedFrame) -> Unit)?) {
        onFrame = listener
    }

    /**
     * Вызывать только после startForeground(FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
     * (см. ScreenCaptureProjectionService) — иначе на Android 14+ SecurityException.
     */
    fun onPermissionResult(resultCode: Int, data: Intent?): Boolean {
        if (resultCode != Activity.RESULT_OK || data == null) {
            Log.w(TAG, "MediaProjection permission denied")
            return false
        }
        projection = manager.getMediaProjection(resultCode, data)
        Log.i(TAG, "MediaProjection получен")
        return true
    }

    fun startCapture(sessionId: String): Boolean {
        val proj = projection ?: return false
        capture.start(proj, sessionId) { frame ->
            onFrame?.invoke(frame)
        }
        return true
    }

    fun updateCaptureContext(
        packageName: String?,
        screenClass: String?,
        redactBounds: List<FramePixelMasker.RedactRect> = emptyList(),
    ) {
        capture.updateContext(packageName, screenClass, redactBounds)
    }

    fun notifyWindowChanged() = capture.requestCaptureOnWindowChange()

    fun notifyGesture() = capture.requestCaptureOnGesture()

    fun isActive(): Boolean = projection != null

    fun isCapturing(): Boolean = capture.isRunning()

    fun stop() {
        capture.stop()
        runCatching { projection?.stop() }
        projection = null
    }

    fun startedEvent(sessionId: String): ObserverEvent = systemEvent(
        sessionId = sessionId,
        type = "screen_capture_started",
        note = "MaskedScreenCapture: opt-in, маска до даунскейла, ${policy.maxWidthPx}px / ${policy.maxFps}fps",
    )

    fun stoppedEvent(sessionId: String): ObserverEvent = systemEvent(
        sessionId = sessionId,
        type = "screen_capture_stopped",
        note = "MaskedScreenCapture остановлен",
    )

    private fun systemEvent(sessionId: String, type: String, note: String) = ObserverEvent.create(
        sessionId = sessionId,
        source = EventSource.SYSTEM,
        type = type,
        payloadJson = buildJsonObject {
            put("note", note)
            put("stub", false)
            put("maskedFrames", true)
            put("maxWidthPx", policy.maxWidthPx)
            put("maxFps", policy.maxFps.toDouble())
        }.toString(),
    )

    companion object {
        private const val TAG = "MediaProjectionStub"
        const val REQUEST_MEDIA_PROJECTION = 1001
    }
}

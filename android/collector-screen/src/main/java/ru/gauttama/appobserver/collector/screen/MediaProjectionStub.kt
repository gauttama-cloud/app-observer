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
import ru.gauttama.appobserver.core.model.ObserverEvent
import java.util.UUID

/**
 * Заглушка MediaProjection (opt-in, выключена по умолчанию).
 * Постоянная запись экрана не используется: только явное согласие пользователя
 * системы + отдельный флаг consent.screenCaptureOptIn.
 */
class MediaProjectionStub(
    context: Context,
) {
    private val manager =
        context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager

    @Volatile
    private var projection: MediaProjection? = null

    fun createScreenCaptureIntent(): Intent = manager.createScreenCaptureIntent()

    fun onPermissionResult(resultCode: Int, data: Intent?): Boolean {
        if (resultCode != Activity.RESULT_OK || data == null) {
            Log.w(TAG, "MediaProjection permission denied")
            return false
        }
        projection = manager.getMediaProjection(resultCode, data)
        Log.i(TAG, "MediaProjection получен (заглушка, кадры не пишем)")
        return true
    }

    fun isActive(): Boolean = projection != null

    fun stop() {
        runCatching { projection?.stop() }
        projection = null
    }

    fun startedEvent(sessionId: String): ObserverEvent = systemEvent(
        sessionId = sessionId,
        type = "screen_capture_started",
        note = "MediaProjection stub: разрешение получено, запись кадров не реализована",
    )

    fun stoppedEvent(sessionId: String): ObserverEvent = systemEvent(
        sessionId = sessionId,
        type = "screen_capture_stopped",
        note = "MediaProjection stub остановлен",
    )

    private fun systemEvent(sessionId: String, type: String, note: String) = ObserverEvent(
        id = UUID.randomUUID().toString(),
        sessionId = sessionId,
        timestampMs = System.currentTimeMillis(),
        source = EventSource.SYSTEM,
        type = type,
        payloadJson = buildJsonObject {
            put("note", note)
            put("stub", true)
        }.toString(),
    )

    companion object {
        private const val TAG = "MediaProjectionStub"
        const val REQUEST_MEDIA_PROJECTION = 1001
    }
}

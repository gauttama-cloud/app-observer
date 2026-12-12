package ru.gauttama.appobserver.session

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import ru.gauttama.appobserver.MainActivity
import ru.gauttama.appobserver.R
import ru.gauttama.appobserver.collector.accessibility.AccessibilitySessionBridge
import ru.gauttama.appobserver.collector.screen.FramePixelMasker
import ru.gauttama.appobserver.collector.screen.MediaProjectionStub
import ru.gauttama.appobserver.core.storage.EventRepository
import ru.gauttama.appobserver.upload.FrameUploadBuffer
import javax.inject.Inject

/**
 * Отдельный FGS с типом [ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION].
 *
 * Android 14+: [android.media.projection.MediaProjectionManager.getMediaProjection]
 * разрешён только после [ServiceCompat.startForeground] с этим типом.
 * Журнал сессии остаётся в [SessionRecordingService] (specialUse) — без смешивания типов.
 */
@AndroidEntryPoint
class ScreenCaptureProjectionService : Service() {

    @Inject
    lateinit var mediaProjectionStub: MediaProjectionStub

    @Inject
    lateinit var repository: EventRepository

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        AccessibilitySessionBridge.onRedactBoundsChanged = null
        scope.cancel()
        super.onDestroy()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> startCapture(intent)
            ACTION_STOP -> stopCapture()
            else -> stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun startCapture(intent: Intent) {
        val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, 0)
        val data = projectionDataExtra(intent)
        val sessionId = intent.getStringExtra(EXTRA_SESSION_ID)
        if (data == null || sessionId.isNullOrBlank()) {
            AccessibilitySessionBridge.recordError("screen-fgs: нет data/sessionId")
            stopSelf()
            return
        }

        ensureChannel()
        val notification = buildNotification()
        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
        } else {
            0
        }
        try {
            // Android 14+: MEDIA_PROJECTION FGS обязан быть foreground до getMediaProjection().
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)
        } catch (t: Throwable) {
            AccessibilitySessionBridge.recordError(
                "screen-fgs.startForeground: ${t.javaClass.simpleName}: ${t.message}",
            )
            stopSelf()
            return
        }

        mediaProjectionStub.setFrameListener { frame ->
            // На сервер — только замаскированные. Сырые (debug) остаются локально в callback.
            if (frame.masked &&
                ru.gauttama.appobserver.core.model.LocalMaskingGate.canUpload()
            ) {
                FrameUploadBuffer.enqueue(frame)
            }
        }
        if (!mediaProjectionStub.onPermissionResult(resultCode, data)) {
            AccessibilitySessionBridge.recordError("screen-fgs: MediaProjection permission denied")
            stopCapture()
            return
        }
        val started = mediaProjectionStub.startCapture(sessionId)
        if (!started) {
            AccessibilitySessionBridge.recordError("screen-fgs: startCapture вернул false")
            stopCapture()
            return
        }
        AccessibilitySessionBridge.onWindowCaptureHint = {
            mediaProjectionStub.notifyWindowChanged()
        }
        AccessibilitySessionBridge.onGestureCaptureHint = {
            mediaProjectionStub.notifyGesture()
        }
        AccessibilitySessionBridge.onRedactBoundsChanged = { bounds ->
            mediaProjectionStub.updateCaptureContext(
                packageName = null,
                screenClass = AccessibilitySessionBridge.lastScreenClass,
                redactBounds = bounds.map { FramePixelMasker.RedactRect.fromLogic(it) },
            )
        }
        // Применить уже накопленные bounds (если a11y успел опубликовать до старта захвата).
        val existing = AccessibilitySessionBridge.latestRedactBounds
        if (existing.isNotEmpty()) {
            mediaProjectionStub.updateCaptureContext(
                packageName = null,
                screenClass = AccessibilitySessionBridge.lastScreenClass,
                redactBounds = existing.map { FramePixelMasker.RedactRect.fromLogic(it) },
            )
        }
        scope.launch {
            repository.appendEvent(mediaProjectionStub.startedEvent(sessionId))
        }
        AccessibilitySessionBridge.clearError()
    }

    private fun stopCapture() {
        AccessibilitySessionBridge.onRedactBoundsChanged = null
        AccessibilitySessionBridge.onWindowCaptureHint = null
        AccessibilitySessionBridge.onGestureCaptureHint = null
        val sessionId = AccessibilitySessionBridge.activeSessionId
        mediaProjectionStub.stop()
        if (sessionId != null) {
            scope.launch {
                runCatching {
                    repository.appendEvent(mediaProjectionStub.stoppedEvent(sessionId))
                }
            }
        }
        runCatching {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        }
        stopSelf()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.screen_capture_notification_channel),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = getString(R.string.screen_capture_notification_channel_desc)
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val pending = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.screen_capture_notification_title))
            .setContentText(getString(R.string.screen_capture_notification_text))
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentIntent(pending)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }

    companion object {
        const val ACTION_START = "ru.gauttama.appobserver.action.START_SCREEN_CAPTURE"
        const val ACTION_STOP = "ru.gauttama.appobserver.action.STOP_SCREEN_CAPTURE"
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_DATA = "projection_data"
        const val EXTRA_SESSION_ID = "session_id"
        private const val CHANNEL_ID = "screen_capture_masked"
        private const val NOTIFICATION_ID = 43

        fun start(context: Context, resultCode: Int, data: Intent, sessionId: String) {
            val intent = Intent(context, ScreenCaptureProjectionService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_RESULT_CODE, resultCode)
                putExtra(EXTRA_DATA, data)
                putExtra(EXTRA_SESSION_ID, sessionId)
            }
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (t: Throwable) {
                AccessibilitySessionBridge.recordError(
                    "screen-fgs.startService: ${t.javaClass.simpleName}: ${t.message}",
                )
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, ScreenCaptureProjectionService::class.java).apply {
                action = ACTION_STOP
            }
            try {
                context.startService(intent)
            } catch (t: Throwable) {
                AccessibilitySessionBridge.recordError(
                    "screen-fgs.stopService: ${t.javaClass.simpleName}: ${t.message}",
                )
            }
        }

        @Suppress("DEPRECATION")
        private fun projectionDataExtra(intent: Intent): Intent? =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(EXTRA_DATA, Intent::class.java)
            } else {
                intent.getParcelableExtra(EXTRA_DATA)
            }
    }
}

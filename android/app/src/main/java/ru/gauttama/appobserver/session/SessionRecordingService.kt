package ru.gauttama.appobserver.session

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import ru.gauttama.appobserver.MainActivity
import ru.gauttama.appobserver.R
import ru.gauttama.appobserver.collector.accessibility.AccessibilitySessionBridge
import ru.gauttama.appobserver.collector.accessibility.EventSink
import ru.gauttama.appobserver.core.model.EventSource
import ru.gauttama.appobserver.core.model.EventThrottler
import ru.gauttama.appobserver.core.model.ObserverEvent
import ru.gauttama.appobserver.core.model.PasswordMasker
import ru.gauttama.appobserver.core.model.SessionInfo
import ru.gauttama.appobserver.core.model.SessionStatus
import ru.gauttama.appobserver.core.storage.AllowlistRepository
import ru.gauttama.appobserver.core.storage.EventRepository
import ru.gauttama.appobserver.device.AccessibilityStatus
import ru.gauttama.appobserver.privacy.ConsentStore
import java.util.UUID
import javax.inject.Inject

/**
 * Минимальный foreground-сервис журнала (не запись экрана/звука).
 * События принимаются только из allowlist (см. AccessibilityService).
 *
 * Android 14: specialUse + POST_NOTIFICATIONS; startForeground в try/catch,
 * чтобы отказ OEM/разрешения не ронял процесс «молча».
 */
@AndroidEntryPoint
class SessionRecordingService : Service() {

    @Inject
    lateinit var repository: EventRepository

    @Inject
    lateinit var allowlistRepository: AllowlistRepository

    @Inject
    lateinit var consentStore: ConsentStore

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val throttler = EventThrottler()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> startSession(intent)
            ACTION_STOP -> stopSession()
        }
        return START_STICKY
    }

    private fun startSession(intent: Intent) {
        if (!consentStore.read().journalConsentGranted) {
            AccessibilitySessionBridge.recordError("fgs: нет согласия на журнал")
            stopSelf()
            return
        }

        if (!canPostNotifications(this)) {
            AccessibilitySessionBridge.recordError(
                "fgs: нет POST_NOTIFICATIONS — разрешите уведомления и нажмите Старт снова",
            )
            stopSelf()
            return
        }

        val sessionId = intent.getStringExtra(EXTRA_SESSION_ID) ?: UUID.randomUUID().toString()
        val allowlist = intent.getStringArrayListExtra(EXTRA_ALLOWLIST)?.toSet().orEmpty()

        ensureChannel()
        val notification = buildQuietNotification()
        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)
        } catch (t: Throwable) {
            AccessibilitySessionBridge.recordError(
                "fgs.startForeground: ${t.javaClass.simpleName}: ${t.message}",
            )
            stopSelf()
            return
        }

        val sink = EventSink { event ->
            val fingerprint = "${event.type}|${event.payloadJson.hashCode()}"
            if (!throttler.shouldAccept(event.type, fingerprint, event.timestampMs)) return@EventSink
            repository.appendEvent(event)
        }
        AccessibilitySessionBridge.resetSessionCounters()
        AccessibilitySessionBridge.activeSessionId = sessionId
        AccessibilitySessionBridge.eventSink = sink
        // Синхронизация с системой: dumpsys Bound / AM list → не ждать только onServiceConnected.
        if (AccessibilityStatus.isObserverServiceBound(this)) {
            AccessibilitySessionBridge.heartbeat()
        }
        val applied = AccessibilitySessionBridge.publishAllowlist(allowlist)

        val settingsOn = AccessibilityStatus.isObserverServiceEnabled(this)
        val connected = AccessibilitySessionBridge.isEffectivelyConnected()
        if (!connected) {
            // Мягко: не травим UI навсегда — heartbeat/события снимут ошибку сами.
            AccessibilitySessionBridge.recordError(
                if (settingsOn) {
                    "a11y: ожидание bind службы — если события не пойдут, выключите и снова включите спец. возможности"
                } else {
                    "a11y: служба выключена в спец. возможностях"
                },
            )
        } else if (!applied) {
            AccessibilitySessionBridge.recordError(
                "a11y: allowlist не применён к serviceInfo — служба не подписана на onAllowlistChanged",
            )
        } else {
            AccessibilitySessionBridge.clearError()
        }

        scope.launch {
            try {
                // Закрыть зависшие ACTIVE до записи новой сессии.
                repository.stopOtherActiveSessions(sessionId)
                val packages = allowlist.ifEmpty { allowlistRepository.getPackageNames() }
                val appliedAgain = AccessibilitySessionBridge.publishAllowlist(packages)
                if (packages.isEmpty()) {
                    AccessibilitySessionBridge.recordError("fgs: пустой allowlist при старте")
                    AccessibilitySessionBridge.clearSessionRuntime()
                    stopSelf()
                    return@launch
                }
                if (!appliedAgain && AccessibilitySessionBridge.isEffectivelyConnected()) {
                    AccessibilitySessionBridge.recordError(
                        "a11y: служба подключена, но callback allowlist отсутствует",
                    )
                }
                val consent = consentStore.read()
                repository.upsertSession(
                    SessionInfo(
                        id = sessionId,
                        targetPackage = packages.sorted().joinToString(","),
                        startedAtMs = System.currentTimeMillis(),
                        status = SessionStatus.ACTIVE,
                        aiAnalysisOptIn = consent.aiAnalysisOptIn,
                    ),
                )
                repository.appendEvent(
                    ObserverEvent(
                        id = UUID.randomUUID().toString(),
                        sessionId = sessionId,
                        timestampMs = System.currentTimeMillis(),
                        source = EventSource.SYSTEM,
                        type = "session_started",
                        payloadJson = buildJsonObject {
                            put("allowlist", JsonArray(packages.map { JsonPrimitive(it) }))
                            put("passwordMask", PasswordMasker.MASK)
                            put("a11yConnected", AccessibilitySessionBridge.isEffectivelyConnected())
                            put("allowlistApplied", appliedAgain)
                        }.toString(),
                    ),
                )
            } catch (t: Throwable) {
                AccessibilitySessionBridge.recordError(
                    "fgs.session: ${t.javaClass.simpleName}: ${t.message}",
                )
                AccessibilitySessionBridge.clearSessionRuntime()
                stopSelf()
            }
        }
    }

    private fun stopSession() {
        val sessionId = AccessibilitySessionBridge.activeSessionId
        AccessibilitySessionBridge.clearSessionRuntime()

        scope.launch {
            try {
                val endedAt = System.currentTimeMillis()
                if (sessionId != null) {
                    repository.appendEvent(
                        ObserverEvent(
                            id = UUID.randomUUID().toString(),
                            sessionId = sessionId,
                            timestampMs = endedAt,
                            source = EventSource.SYSTEM,
                            type = "session_stopped",
                            payloadJson = "{}",
                        ),
                    )
                    repository.stopSession(sessionId, endedAt)
                }
                // Любые остальные ACTIVE (force-stop / повторный Старт без Стоп).
                repository.stopAllActiveSessions(endedAt)
            } catch (t: Throwable) {
                AccessibilitySessionBridge.recordError(
                    "fgs.stop: ${t.javaClass.simpleName}: ${t.message}",
                )
            }
        }

        try {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        } catch (_: Throwable) {
            // ignore
        }
        stopSelf()
    }

    override fun onDestroy() {
        // На случай kill FGS без ACTION_STOP — закрыть ACTIVE синхронно (короткий Room UPDATE).
        val sessionId = AccessibilitySessionBridge.activeSessionId
        AccessibilitySessionBridge.clearSessionRuntime()
        try {
            kotlinx.coroutines.runBlocking(Dispatchers.IO) {
                val endedAt = System.currentTimeMillis()
                if (sessionId != null) {
                    repository.stopSession(sessionId, endedAt)
                }
                repository.stopAllActiveSessions(endedAt)
            }
        } catch (_: Throwable) {
            // ignore
        }
        scope.cancel()
        super.onDestroy()
    }

    private fun ensureChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.session_notification_channel),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = getString(R.string.session_notification_channel_desc)
            setShowBadge(false)
            enableVibration(false)
            setSound(null, null)
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildQuietNotification(): Notification {
        val pending = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.session_notification_title))
            .setContentText(getString(R.string.session_notification_text))
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentIntent(pending)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }

    companion object {
        const val ACTION_START = "ru.gauttama.appobserver.action.START_SESSION"
        const val ACTION_STOP = "ru.gauttama.appobserver.action.STOP_SESSION"
        const val EXTRA_SESSION_ID = "session_id"
        const val EXTRA_ALLOWLIST = "allowlist"
        private const val CHANNEL_ID = "session_journal_quiet"
        private const val NOTIFICATION_ID = 42

        fun canPostNotifications(context: Context): Boolean {
            if (Build.VERSION.SDK_INT < 33) return true
            val granted = ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return false
            return NotificationManagerCompat.from(context).areNotificationsEnabled()
        }

        fun start(context: Context, sessionId: String, allowlist: List<String>) {
            val intent = Intent(context, SessionRecordingService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_SESSION_ID, sessionId)
                putStringArrayListExtra(EXTRA_ALLOWLIST, ArrayList(allowlist))
            }
            try {
                context.startForegroundService(intent)
            } catch (t: Throwable) {
                AccessibilitySessionBridge.recordError(
                    "fgs.startService: ${t.javaClass.simpleName}: ${t.message}",
                )
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, SessionRecordingService::class.java).apply {
                action = ACTION_STOP
            }
            try {
                context.startService(intent)
            } catch (t: Throwable) {
                AccessibilitySessionBridge.recordError(
                    "fgs.stopService: ${t.javaClass.simpleName}: ${t.message}",
                )
            }
        }
    }
}

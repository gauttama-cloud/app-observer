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
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import ru.gauttama.appobserver.MainActivity
import ru.gauttama.appobserver.R
import ru.gauttama.appobserver.collector.accessibility.AccessibilitySessionBridge
import ru.gauttama.appobserver.collector.accessibility.EventSink
import ru.gauttama.appobserver.collector.voice.VoiceFrustrationMonitor
import ru.gauttama.appobserver.config.ObserverSettingsStore
import ru.gauttama.appobserver.core.model.EventClock
import ru.gauttama.appobserver.core.model.EventSource
import ru.gauttama.appobserver.core.model.EventThrottler
import ru.gauttama.appobserver.core.model.LatencyInput
import ru.gauttama.appobserver.core.model.LatencyObservation
import ru.gauttama.appobserver.core.model.LatencyTracker
import ru.gauttama.appobserver.core.model.ObserverEvent
import ru.gauttama.appobserver.core.model.PasswordMasker
import ru.gauttama.appobserver.core.model.SessionInfo
import ru.gauttama.appobserver.core.model.SessionStatus
import ru.gauttama.appobserver.core.model.UploadConstraints
import ru.gauttama.appobserver.core.model.UploadFlushPolicy
import ru.gauttama.appobserver.core.storage.AllowlistRepository
import ru.gauttama.appobserver.core.storage.EventRepository
import ru.gauttama.appobserver.device.AccessibilityStatus
import ru.gauttama.appobserver.privacy.ConsentStore
import ru.gauttama.appobserver.upload.SessionUploadScheduler
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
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

    @Inject
    lateinit var settingsStore: ObserverSettingsStore

    @Inject
    lateinit var voiceFrustrationMonitor: VoiceFrustrationMonitor

    @Inject
    lateinit var uploadConstraints: UploadConstraints

    @Inject
    lateinit var uploadScheduler: SessionUploadScheduler

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val throttler = EventThrottler()
    private val latencyTracker = LatencyTracker()
    private val payloadJson = Json { ignoreUnknownKeys = true }
    private val lastLatency = AtomicReference<LastLatency?>(null)
    private var hangWatchJob: Job? = null
    private var flushJob: Job? = null
    private val eventsSinceFlush = AtomicInteger(0)
    private val lastFlushAtMs = AtomicLong(0L)

    private data class LastLatency(
        val eventId: String,
        val atMs: Long,
    )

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
        // Новая сессия: маскировка всегда вкл (отладочный тоггл сбрасывается).
        consentStore.onSessionStartResetMasking()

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

        val latencyConfig = settingsStore.latencyConfig()
        latencyTracker.updateConfig(latencyConfig)
        latencyTracker.reset()
        lastLatency.set(null)

        val sink = EventSink { event ->
            val stamped = AccessibilitySessionBridge.assignSeqIfNeeded(
                ensureEventTiming(event),
            )
            // Latency видит события до throttle (иначе content_changed часто теряется).
            handleLatencySignal(sessionId, stamped)
            val fingerprint = "${stamped.type}|${stamped.payloadJson.hashCode()}"
            if (!throttler.shouldAccept(stamped.type, fingerprint, stamped.timestampMs)) return@EventSink
            persistAndMaybeFlush(sessionId, stamped)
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

        startHangWatcher(sessionId)
        maybeStartVoiceFrustration(sessionId)
        startRealtimeFlush(sessionId)

        scope.launch {
            try {
                // Закрыть зависшие ACTIVE до записи новой сессии.
                repository.stopOtherActiveSessions(sessionId)
                val packages = allowlist.ifEmpty { allowlistRepository.getPackageNames() }
                val appliedAgain = AccessibilitySessionBridge.publishAllowlist(packages)
                    if (packages.isEmpty()) {
                    AccessibilitySessionBridge.recordError("fgs: пустой allowlist при старте")
                    stopVoiceFrustration()
                    hangWatchJob?.cancel()
                    stopRealtimeFlush()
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
                val voiceAvail = voiceFrustrationMonitor.availability().name
                repository.upsertSession(
                    SessionInfo(
                        id = sessionId,
                        targetPackage = packages.sorted().joinToString(","),
                        startedAtMs = System.currentTimeMillis(),
                        status = SessionStatus.ACTIVE,
                        aiAnalysisOptIn = consent.aiAnalysisOptIn,
                    ),
                )
                persistAndMaybeFlush(
                    sessionId,
                    AccessibilitySessionBridge.assignSeqIfNeeded(
                        ObserverEvent.create(
                            sessionId = sessionId,
                            source = EventSource.SYSTEM,
                            type = "session_started",
                            payloadJson = buildJsonObject {
                                put("allowlist", JsonArray(packages.map { JsonPrimitive(it) }))
                                put("passwordMask", PasswordMasker.MASK)
                                put("a11yConnected", AccessibilitySessionBridge.isEffectivelyConnected())
                                put("allowlistApplied", appliedAgain)
                                put("latencyThresholdMs", latencyConfig.thresholdMs)
                                put("latencyHangTimeoutMs", latencyConfig.hangTimeoutMs)
                                put("voiceFrustrationOptIn", consent.voiceFrustrationOptIn)
                                put("voiceFrustrationAvailability", voiceAvail)
                            }.toString(),
                        ),
                    ),
                )
            } catch (t: Throwable) {
                AccessibilitySessionBridge.recordError(
                    "fgs.session: ${t.javaClass.simpleName}: ${t.message}",
                )
                stopVoiceFrustration()
                hangWatchJob?.cancel()
                stopRealtimeFlush()
                AccessibilitySessionBridge.clearSessionRuntime()
                stopSelf()
            }
        }
    }

    private fun stopSession() {
        val sessionId = AccessibilitySessionBridge.activeSessionId
        stopVoiceFrustration()
        hangWatchJob?.cancel()
        hangWatchJob = null
        stopRealtimeFlush()
        latencyTracker.reset()
        lastLatency.set(null)
        val stamp = EventClock.system().stamp()
        val endedAt = stamp.wallClockUtcMs
        val stoppedEvent = sessionId?.let { id ->
            AccessibilitySessionBridge.assignSeqIfNeeded(
                ObserverEvent(
                    id = UUID.randomUUID().toString(),
                    sessionId = id,
                    timestampMs = endedAt,
                    source = EventSource.SYSTEM,
                    type = "session_stopped",
                    payloadJson = "{}",
                    elapsedRealtimeNanos = stamp.elapsedRealtimeNanos,
                ),
            )
        }
        AccessibilitySessionBridge.clearSessionRuntime()

        scope.launch {
            try {
                if (sessionId != null && stoppedEvent != null) {
                    repository.appendEvent(stoppedEvent)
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
        stopVoiceFrustration()
        hangWatchJob?.cancel()
        stopRealtimeFlush()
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

    private suspend fun persistAndMaybeFlush(sessionId: String, event: ObserverEvent) {
        repository.appendEvent(event)
        onEventPersisted(sessionId)
    }

    /** Счётчик событий + порог K → enqueue (пассивно, без UI). */
    private fun onEventPersisted(sessionId: String) {
        val count = eventsSinceFlush.incrementAndGet()
        val effective = settingsStore.uploadConstraints(uploadConstraints)
        if (!effective.isServerConfigured) return
        if (!UploadFlushPolicy.shouldFlushByCount(count, effective.flushEventThreshold)) return
        requestIncrementalFlush(sessionId)
    }

    private fun startRealtimeFlush(sessionId: String) {
        stopRealtimeFlush()
        eventsSinceFlush.set(0)
        lastFlushAtMs.set(System.currentTimeMillis())
        flushJob = scope.launch {
            while (isActive) {
                val effective = settingsStore.uploadConstraints(uploadConstraints)
                val intervalSec = effective.flushIntervalSeconds
                if (intervalSec <= 0L) {
                    delay(1_000L)
                    continue
                }
                delay(intervalSec * 1_000L)
                if (!isActive) break
                if (!effective.isServerConfigured) continue
                if (eventsSinceFlush.get() <= 0) continue
                if (!UploadFlushPolicy.shouldFlushByTime(
                        lastFlushAtMs = lastFlushAtMs.get(),
                        nowMs = System.currentTimeMillis(),
                        intervalSeconds = intervalSec,
                    )
                ) {
                    continue
                }
                requestIncrementalFlush(sessionId)
            }
        }
    }

    private fun requestIncrementalFlush(sessionId: String) {
        eventsSinceFlush.set(0)
        lastFlushAtMs.set(System.currentTimeMillis())
        uploadScheduler.enqueue(sessionId, SessionUploadScheduler.REASON_INCREMENTAL)
    }

    private fun stopRealtimeFlush() {
        flushJob?.cancel()
        flushJob = null
        eventsSinceFlush.set(0)
    }

    private suspend fun handleLatencySignal(sessionId: String, event: ObserverEvent) {
        if (event.source != EventSource.TARGET_APP &&
            event.source != EventSource.OPERATOR
        ) {
            return
        }
        if (event.type !in LatencyTracker.ACTION_TYPES &&
            event.type !in LatencyTracker.RESPONSE_TYPES
        ) {
            return
        }
        // view_clicked дублирует tap → latency только от tap / прочих действий.
        if (event.type == "view_clicked" || event.type == "view_long_clicked") return
        val input = toLatencyInput(event) ?: return
        val observation = latencyTracker.onEvent(input) ?: return
        persistLatency(sessionId, observation)
    }

    private suspend fun persistLatency(sessionId: String, observation: LatencyObservation) {
        val event = AccessibilitySessionBridge.assignSeqIfNeeded(
            LatencyEventFactory.latency(sessionId, observation),
        )
        lastLatency.set(LastLatency(event.id, event.timestampMs))
        persistAndMaybeFlush(sessionId, event)
        AccessibilitySessionBridge.recordEvent(LatencyEventFactory.TYPE_LATENCY)
    }

    /** Дописывает elapsedRealtimeNanos, если событие создано без штампа. */
    private fun ensureEventTiming(event: ObserverEvent): ObserverEvent {
        if (event.elapsedRealtimeNanos > 0L) return event
        val stamp = EventClock.system().stamp()
        return event.copy(
            timestampMs = if (event.timestampMs > 0L) event.timestampMs else stamp.wallClockUtcMs,
            elapsedRealtimeNanos = stamp.elapsedRealtimeNanos,
        )
    }

    private fun toLatencyInput(event: ObserverEvent): LatencyInput? {
        val obj = runCatching {
            payloadJson.parseToJsonElement(event.payloadJson).jsonObject
        }.getOrNull() ?: return null
        val className = obj.stringProp("screenClass")
            ?: obj.stringProp("elementClass")
            ?: obj.stringProp("className")
        return LatencyInput(
            type = event.type,
            packageName = obj.stringProp("packageName"),
            className = className,
            timestampMs = event.timestampMs,
            relatedActionEventId = if (event.type == "tap") event.id else null,
        )
    }

    private fun JsonObject.stringProp(key: String): String? =
        this[key]?.jsonPrimitive?.contentOrNull

    private fun startHangWatcher(sessionId: String) {
        hangWatchJob?.cancel()
        hangWatchJob = scope.launch {
            while (isActive) {
                delay(500L)
                val hung = latencyTracker.onTick(System.currentTimeMillis()) ?: continue
                persistLatency(sessionId, hung)
            }
        }
    }

    private fun maybeStartVoiceFrustration(sessionId: String) {
        val consent = consentStore.read()
        if (!consent.voiceFrustrationOptIn) return
        val micGranted = ContextCompat.checkSelfPermission(
            this,
            android.Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
        if (!micGranted) {
            AccessibilitySessionBridge.recordError(
                "voice_frustration: нет RECORD_AUDIO — включите тумблер и разрешите микрофон",
            )
            return
        }
        when (voiceFrustrationMonitor.availability()) {
            VoiceFrustrationMonitor.Availability.UNSUPPORTED -> {
                AccessibilitySessionBridge.recordError(
                    "voice_frustration: on-device SpeechRecognizer недоступен (облако не используется)",
                )
            }
            VoiceFrustrationMonitor.Availability.READY -> {
                voiceFrustrationMonitor.start { detectedAtMs ->
                    scope.launch {
                        val nearest = lastLatency.get()
                        val event = AccessibilitySessionBridge.assignSeqIfNeeded(
                            ensureEventTiming(
                                LatencyEventFactory.voiceFrustration(
                                    sessionId = sessionId,
                                    detectedAtMs = detectedAtMs,
                                    nearestLatencyEventId = nearest?.eventId,
                                    nearestLatencyAtMs = nearest?.atMs,
                                ),
                            ),
                        )
                        persistAndMaybeFlush(sessionId, event)
                        AccessibilitySessionBridge.recordEvent(
                            LatencyEventFactory.TYPE_VOICE_FRUSTRATION,
                        )
                    }
                }
            }
        }
    }

    private fun stopVoiceFrustration() {
        runCatching { voiceFrustrationMonitor.stop() }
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

package ru.gauttama.appobserver.ui

import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.gauttama.appobserver.apps.InstalledAppsCatalog
import ru.gauttama.appobserver.apps.LaunchableApp
import ru.gauttama.appobserver.collector.accessibility.AccessibilitySessionBridge
import ru.gauttama.appobserver.collector.screen.MediaProjectionStub
import ru.gauttama.appobserver.collector.voice.VoiceCommentCollector
import ru.gauttama.appobserver.collector.voice.VoiceFrustrationMonitor
import ru.gauttama.appobserver.config.ObserverSettingsStore
import ru.gauttama.appobserver.config.RemoteConfigClient
import ru.gauttama.appobserver.config.RemoteTogglesSync
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import ru.gauttama.appobserver.BuildConfig
import ru.gauttama.appobserver.core.model.AppListOrdering
import ru.gauttama.appobserver.core.model.ServerSettingsLogic
import ru.gauttama.appobserver.core.model.SessionControlsLogic
import ru.gauttama.appobserver.core.model.UploadConstraints
import ru.gauttama.appobserver.core.storage.AllowlistRepository
import ru.gauttama.appobserver.core.storage.EventRepository
import ru.gauttama.appobserver.device.AccessibilityStatus
import ru.gauttama.appobserver.device.DevicePowerHints
import ru.gauttama.appobserver.export.SessionExporter
import ru.gauttama.appobserver.privacy.ConsentStore
import ru.gauttama.appobserver.privacy.DeviceIdentity
import ru.gauttama.appobserver.session.ScreenCaptureProjectionService
import ru.gauttama.appobserver.session.SessionRecordingService
import ru.gauttama.appobserver.upload.SessionUploadScheduler
import java.util.UUID
import javax.inject.Inject

data class SessionUiState(
    val isRecording: Boolean = false,
    val sessionId: String? = null,
    val apps: List<LaunchableApp> = emptyList(),
    val appsLoading: Boolean = true,
    val allowlist: Set<String> = emptySet(),
    val allowlistLabels: Map<String, String> = emptyMap(),
    val searchQuery: String = "",
    val statusMessage: String = "Выберите приложения для наблюдения",
    val eventCount: Int = 0,
    val consentGranted: Boolean = false,
    val screenCaptureEnabled: Boolean = false,
    /**
     * Отладочный тоггл «отключить маскировку» (true = маска выкл).
     * По умолчанию false (маска вкл); persist до явного включения пользователем.
     */
    val maskingDisabledDebug: Boolean = false,
    val voiceEnabled: Boolean = false,
    val voiceFrustrationEnabled: Boolean = false,
    val voiceFrustrationAvailable: Boolean = false,
    val aiAnalysisOptIn: Boolean = false,
    val latencyThresholdMs: Long = 1_000L,
    val showConsent: Boolean = true,
    val serverConfigured: Boolean = false,
    val serverBaseUrl: String = "",
    val deviceApiKey: String = "",
    val batteryOptimizationsIgnored: Boolean = true,
    val accessibilityEnabled: Boolean = false,
    /** Служба реально подключена (onServiceConnected), не только «вкл» в настройках. */
    val serviceConnected: Boolean = false,
    val notificationsGranted: Boolean = true,
    val lastEventAtMs: Long? = null,
    val lastEventType: String? = null,
    val bridgeEventsEmitted: Long = 0,
    val bridgeEventsSeen: Long = 0,
    val bridgeEventsSkipped: Long = 0,
    val lastSeenPackage: String? = null,
    val lastSkippedPackage: String? = null,
    val lastSkipReason: String? = null,
    val allowlistAppliedToService: Boolean = false,
    val lastError: String? = null,
) {
    /** Список для LazyColumn: выбранные сверху, поиск, без лагов на UI. */
    val displayApps: List<LaunchableApp>
        get() {
            val ordered = AppListOrdering.orderedForDisplay(
                apps = apps.map {
                    AppListOrdering.Item(packageName = it.packageName, label = it.label)
                },
                allowlist = allowlist,
                searchQuery = searchQuery,
            )
            val byPkg = apps.associateBy { it.packageName }
            return ordered.mapNotNull { byPkg[it.packageName] }
        }

    val selectedCount: Int get() = allowlist.size

    val selectedAppsSummary: String
        get() {
            if (allowlist.isEmpty()) return "не выбрано (сбор выключен)"
            return allowlist
                .map { pkg -> allowlistLabels[pkg]?.takeIf { it.isNotBlank() } ?: pkg }
                .sorted()
                .joinToString(", ")
        }

    /** Доступность Старт/Стоп + текст причины, если Старт заблокирован. */
    val controls: SessionControlsLogic.Controls
        get() = SessionControlsLogic.compute(
            consentGranted = consentGranted,
            isRecording = isRecording,
            allowlistEmpty = allowlist.isEmpty(),
            accessibilityEnabled = accessibilityEnabled,
        )
}

@HiltViewModel
class SessionViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: EventRepository,
    private val allowlistRepository: AllowlistRepository,
    private val appsCatalog: InstalledAppsCatalog,
    private val voiceCollector: VoiceCommentCollector,
    private val voiceFrustrationMonitor: VoiceFrustrationMonitor,
    private val mediaProjectionStub: MediaProjectionStub,
    private val consentStore: ConsentStore,
    private val settingsStore: ObserverSettingsStore,
    private val deviceIdentity: DeviceIdentity,
    private val uploadConstraints: UploadConstraints,
    private val remoteConfigClient: RemoteConfigClient,
    private val remoteTogglesSync: RemoteTogglesSync,
    private val sessionExporter: SessionExporter,
    private val uploadScheduler: SessionUploadScheduler,
) : ViewModel() {

    private val _state = MutableStateFlow(
        SessionUiState(
            serverConfigured = settingsStore.uploadConstraints(uploadConstraints).isServerConfigured,
            serverBaseUrl = settingsStore.serverBaseUrl(),
            deviceApiKey = settingsStore.deviceApiKey(),
            batteryOptimizationsIgnored = DevicePowerHints.isIgnoringBatteryOptimizations(context),
            accessibilityEnabled = AccessibilityStatus.isObserverServiceEnabled(context),
            notificationsGranted = SessionRecordingService.canPostNotifications(context),
            serviceConnected = AccessibilitySessionBridge.isEffectivelyConnected(),
            voiceFrustrationAvailable = voiceFrustrationMonitor.availability() ==
                VoiceFrustrationMonitor.Availability.READY,
            latencyThresholdMs = settingsStore.latencyThresholdMs(),
            statusMessage = "Выберите приложения для наблюдения и нажмите «Сохранить».",
        ),
    )
    val state: StateFlow<SessionUiState> = _state.asStateFlow()

    val allowlistFlow = allowlistRepository.observeAllowlist()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private var eventsJob: Job? = null

    init {
        // Ключ/URL из BuildConfig — без ввода на экране.
        settingsStore.ensureDeviceApiKeyFromBuild()
        refreshConsent()
        refreshServiceStatuses()
        refreshInstalledApps()
        viewModelScope.launch {
            allowlistRepository.observeAllowlist().collect { entities ->
                val names = entities.map { it.packageName }.toSet()
                val labels = entities.associate { it.packageName to it.label }
                AccessibilitySessionBridge.publishAllowlist(names)
                _state.update {
                    it.copy(
                        allowlist = names,
                        allowlistLabels = labels,
                        statusMessage = statusFor(
                            it.consentGranted,
                            names,
                            it.isRecording,
                            it.sessionId,
                            it.eventCount,
                        ),
                    )
                }
            }
        }
        // Живое обновление «служба вкл» (ContentObserver + AccessibilityManager), не только onResume.
        viewModelScope.launch {
            AccessibilityStatus.observeEnabled(context).collect { enabled ->
                _state.update { it.copy(accessibilityEnabled = enabled) }
            }
        }
        viewModelScope.launch {
            AccessibilitySessionBridge.diagnostics.collect { d ->
                _state.update {
                    it.copy(
                        serviceConnected = d.isEffectivelyConnected(),
                        bridgeEventsEmitted = d.eventsEmitted,
                        bridgeEventsSeen = d.eventsSeen,
                        bridgeEventsSkipped = d.eventsSkipped,
                        lastSeenPackage = d.lastSeenPackage,
                        lastSkippedPackage = d.lastSkippedPackage,
                        lastSkipReason = d.lastSkipReason,
                        allowlistAppliedToService = d.allowlistAppliedToService,
                        lastEventAtMs = d.lastEventAtMs,
                        lastEventType = d.lastEventType,
                        lastError = d.lastError,
                    )
                }
            }
        }
        viewModelScope.launch {
            runCatching {
                remoteConfigClient.fetchSuggestedAllowlist(deviceIdentity.hashedDeviceToken())
            }.onSuccess { suggestions ->
                if (suggestions.isNotEmpty()) {
                    allowlistRepository.mergeServerSuggestions(suggestions)
                }
            }.onFailure { e ->
                Log.i(TAG, "GET /config недоступен (опционально): ${e.message}")
            }
        }
        // AO-26: poll тоглов с сервера (LWW); локальные изменения пушим отдельно.
        viewModelScope.launch {
            while (isActive) {
                remoteTogglesSync.pollAndApply(deviceIdentity.hashedDeviceToken())
                refreshConsent()
                delay(TOGGLES_POLL_MS)
            }
        }
    }

    private fun pushTogglesAsync() {
        viewModelScope.launch {
            remoteTogglesSync.pushLocal(deviceIdentity.hashedDeviceToken())
        }
    }

    private fun statusFor(
        consent: Boolean,
        allowlist: Set<String>,
        recording: Boolean,
        sessionId: String?,
        eventCount: Int,
    ): String {
        if (!consent) return "Нужно явное согласие перед сбором событий."
        if (allowlist.isEmpty()) {
            return "Ничего не выбрано — события не собираются. Отметьте приложения ниже."
        }
        return if (recording) {
            "Сессия · событий: $eventCount"
        } else {
            "Выбрано: ${allowlist.size}. Можно запустить сессию."
        }
    }

    fun refreshConsent() {
        val consent = consentStore.read()
        _state.update {
            val granted = consent.journalConsentGranted
            it.copy(
                consentGranted = granted,
                screenCaptureEnabled = consent.screenCaptureOptIn,
                maskingDisabledDebug = consentStore.isMaskingDisableToggleOn(),
                voiceEnabled = consent.voiceOptIn,
                voiceFrustrationEnabled = consent.voiceFrustrationOptIn,
                voiceFrustrationAvailable = voiceFrustrationMonitor.availability() ==
                    VoiceFrustrationMonitor.Availability.READY,
                aiAnalysisOptIn = consent.aiAnalysisOptIn,
                latencyThresholdMs = settingsStore.latencyThresholdMs(),
                showConsent = !granted,
                statusMessage = statusFor(
                    granted,
                    it.allowlist,
                    it.isRecording,
                    it.sessionId,
                    it.eventCount,
                ),
            )
        }
    }

    fun refreshServiceStatuses() {
        if (AccessibilityStatus.isObserverServiceBound(context)) {
            AccessibilitySessionBridge.heartbeat()
        }
        _state.update {
            it.copy(
                batteryOptimizationsIgnored = DevicePowerHints.isIgnoringBatteryOptimizations(context),
                accessibilityEnabled = AccessibilityStatus.isObserverServiceEnabled(context),
                notificationsGranted = SessionRecordingService.canPostNotifications(context),
                serviceConnected = AccessibilitySessionBridge.isEffectivelyConnected(),
                lastError = AccessibilitySessionBridge.diagnostics.value.lastError,
            )
        }
    }

    fun refreshBatteryStatus() = refreshServiceStatuses()

    fun setAiAnalysisOptIn(enabled: Boolean) {
        consentStore.setAiAnalysisOptIn(enabled)
        _state.update { it.copy(aiAnalysisOptIn = enabled) }
        pushTogglesAsync()
    }

    /** Голосовой комментарий (не триггер мата). По умолчанию выкл. */
    fun setVoiceOptIn(enabled: Boolean) {
        consentStore.setVoiceOptIn(enabled)
        _state.update { it.copy(voiceEnabled = enabled) }
        pushTogglesAsync()
    }

    /**
     * Тумблер замаскированных кадров экрана. По умолчанию выкл.
     * Включение потребует системного согласия MediaProjection при старте захвата.
     * Наблюдатель по-прежнему ничего не нажимает — только пассивный VirtualDisplay.
     */
    fun setScreenCaptureOptIn(enabled: Boolean) {
        consentStore.setScreenCaptureOptIn(enabled)
        if (!enabled) {
            ScreenCaptureProjectionService.stop(context)
        }
        _state.update {
            it.copy(
                screenCaptureEnabled = enabled,
                statusMessage = if (enabled) {
                    "Кадры экрана вкл (opt-in). Маска ПДн до сжатия. Нужно разрешение системы."
                } else {
                    "Кадры экрана выкл."
                },
            )
        }
        pushTogglesAsync()
    }

    /**
     * Отладочный тоггл: отключить маскировку ПДн локально.
     * Выгрузка на Beget при выключенной маске блокируется.
     * Состояние persist: остаётся выкл, пока пользователь сам не включит.
     */
    fun setMaskingDisabledDebug(disabled: Boolean) {
        consentStore.setMaskingDisabled(disabled)
        _state.update {
            it.copy(
                maskingDisabledDebug = consentStore.isMaskingDisableToggleOn(),
                statusMessage = if (disabled) {
                    "МАСКИРОВКА ВЫКЛ (отладка). Выгрузка на сервер заблокирована. Включите тоггл сами, чтобы вернуть маску."
                } else {
                    "Маскировка включена. Выгрузка снова разрешена."
                },
            )
        }
        pushTogglesAsync()
    }

    /**
     * Тумблер on-device voice_frustration. По умолчанию выкл.
     * Включение требует RECORD_AUDIO (запрашивает UI); без on-device API не активируется.
     */
    fun setVoiceFrustrationOptIn(enabled: Boolean) {
        if (enabled) {
            if (voiceFrustrationMonitor.availability() != VoiceFrustrationMonitor.Availability.READY) {
                consentStore.setVoiceFrustrationOptIn(false)
                _state.update {
                    it.copy(
                        voiceFrustrationEnabled = false,
                        voiceFrustrationAvailable = false,
                        statusMessage = "Голосовой триггер недоступен: нет on-device SpeechRecognizer " +
                            "(облако не используется).",
                    )
                }
                return
            }
        }
        consentStore.setVoiceFrustrationOptIn(enabled)
        _state.update {
            it.copy(
                voiceFrustrationEnabled = enabled,
                voiceFrustrationAvailable = voiceFrustrationMonitor.availability() ==
                    VoiceFrustrationMonitor.Availability.READY,
                statusMessage = if (enabled) {
                    "Голосовой триггер вкл (on-device). Текст/звук не сохраняются. " +
                        "Перезапустите сессию, чтобы применить."
                } else {
                    "Голосовой триггер выкл."
                },
            )
        }
        pushTogglesAsync()
    }

    fun grantConsentForSkeleton() {
        consentStore.grantJournalConsent()
        consentStore.setScreenCaptureOptIn(false)
        consentStore.setVoiceOptIn(false)
        consentStore.setVoiceFrustrationOptIn(false)
        refreshConsent()
        refreshServiceStatuses()
        _state.update { it.copy(showConsent = false) }
    }

    fun revokeConsentAndDelete() {
        viewModelScope.launch {
            if (_state.value.isRecording) {
                SessionRecordingService.stop(context)
            }
            ScreenCaptureProjectionService.stop(context)
            eventsJob?.cancel()
            eventsJob = null
            repository.deleteAllLocalData()
            allowlistRepository.clear()
            consentStore.revokeAll()
            deviceIdentity.clear()
            AccessibilitySessionBridge.publishAllowlist(emptySet())
            AccessibilitySessionBridge.clearSessionRuntime()
            val upload = settingsStore.uploadConstraints(uploadConstraints)
            _state.update {
                SessionUiState(
                    apps = it.apps,
                    appsLoading = false,
                    showConsent = true,
                    serverConfigured = upload.isServerConfigured,
                    serverBaseUrl = upload.serverBaseUrl,
                    deviceApiKey = upload.deviceApiKey,
                    batteryOptimizationsIgnored =
                        DevicePowerHints.isIgnoringBatteryOptimizations(context),
                    accessibilityEnabled = AccessibilityStatus.isObserverServiceEnabled(context),
                    notificationsGranted = SessionRecordingService.canPostNotifications(context),
                    serviceConnected = AccessibilitySessionBridge.isEffectivelyConnected(),
                    voiceFrustrationAvailable = voiceFrustrationMonitor.availability() ==
                        VoiceFrustrationMonitor.Availability.READY,
                    latencyThresholdMs = settingsStore.latencyThresholdMs(),
                    statusMessage = "Согласие отозвано, локальные данные и allowlist удалены.",
                )
            }
        }
    }

    /** Загрузка launcher-приложений на IO (иконки + метки). */
    fun refreshInstalledApps() {
        viewModelScope.launch {
            _state.update { it.copy(appsLoading = true) }
            val apps = runCatching { appsCatalog.listLaunchableApps() }
                .onFailure { e ->
                    Log.e(TAG, "Не удалось загрузить приложения", e)
                    AccessibilitySessionBridge.recordError(
                        "apps: ${e.javaClass.simpleName}: ${e.message}",
                    )
                }
                .getOrDefault(emptyList())
            if (apps.isEmpty()) {
                AccessibilitySessionBridge.recordError(
                    "apps: список launcher пуст (проверьте <queries> / OEM)",
                )
            }
            _state.update { it.copy(apps = apps, appsLoading = false) }
        }
    }

    fun onSearchQueryChange(query: String) {
        _state.update { it.copy(searchQuery = query) }
    }

    /** Мгновенное сохранение в Room allowlist. */
    fun toggleApp(packageName: String, label: String, selected: Boolean) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                allowlistRepository.toggleLocal(packageName, label, selected)
            }
        }
    }

    /**
     * Старт сессии. Вызывать **после** выдачи POST_NOTIFICATIONS (Android 13+),
     * иначе FGS на Realme/Android 14 падает молча.
     */
    fun startSession() {
        refreshServiceStatuses()
        val snapshot = _state.value
        val controls = snapshot.controls
        if (!controls.startEnabled) {
            _state.update {
                it.copy(
                    statusMessage = controls.startHintMessage
                        ?: "Старт недоступен — проверьте allowlist и Accessibility",
                )
            }
            return
        }
        if (!SessionRecordingService.canPostNotifications(context)) {
            AccessibilitySessionBridge.recordError(
                "Старт: нет разрешения на уведомления (нужно для FGS Android 14)",
            )
            _state.update {
                it.copy(
                    notificationsGranted = false,
                    statusMessage = "Разрешите уведомления, затем снова нажмите «Старт».",
                )
            }
            return
        }
        val allowlist = snapshot.allowlist
        val sessionId = UUID.randomUUID().toString()
        // Тоггл маскировки persist: старт сессии его не сбрасывает.
        val maskingOff = consentStore.isMaskingDisableToggleOn()
        SessionRecordingService.start(context, sessionId, allowlist.toList())
        _state.update {
            it.copy(
                isRecording = true,
                sessionId = sessionId,
                eventCount = 0,
                notificationsGranted = true,
                maskingDisabledDebug = maskingOff,
                statusMessage = statusFor(true, allowlist, true, sessionId, 0),
            )
        }
        eventsJob?.cancel()
        eventsJob = viewModelScope.launch {
            repository.observeEvents(sessionId).collect { events ->
                _state.update { state ->
                    state.copy(
                        eventCount = events.size,
                        statusMessage = statusFor(
                            state.consentGranted,
                            state.allowlist,
                            state.isRecording,
                            state.sessionId,
                            events.size,
                        ),
                    )
                }
            }
        }
    }

    fun stopSession() {
        val sessionId = _state.value.sessionId
        SessionRecordingService.stop(context)
        ScreenCaptureProjectionService.stop(context)
        eventsJob?.cancel()
        eventsJob = null
        val upload = settingsStore.uploadConstraints(uploadConstraints)
        val uploadHint = if (upload.isServerConfigured) {
            "Финальная выгрузка поставлена в очередь."
        } else {
            "Сервер/ключ не заданы — события в буфере. Экспорт сессии."
        }
        _state.update {
            it.copy(
                isRecording = false,
                statusMessage = "Сессия остановлена. ${it.selectedAppsSummary}. $uploadHint",
            )
        }
        if (sessionId != null) {
            uploadScheduler.enqueue(sessionId, SessionUploadScheduler.REASON_FINAL)
        }
    }

    fun exportSessionAsync(onReady: (Intent?) -> Unit) {
        val sessionId = _state.value.sessionId
        if (sessionId == null) {
            _state.update { it.copy(statusMessage = "Нет сессии для экспорта") }
            onReady(null)
            return
        }
        viewModelScope.launch {
            val events = withContext(Dispatchers.IO) { repository.listEvents(sessionId) }
            val intent = sessionExporter.createShareIntent(
                context = context,
                sessionId = sessionId,
                events = events,
                allowlist = _state.value.allowlist,
                allowlistLabels = _state.value.allowlistLabels,
            )
            _state.update {
                it.copy(statusMessage = "Экспорт: ${events.size} событий (замаскированный JSON)")
            }
            onReady(Intent.createChooser(intent, "Экспорт сессии"))
        }
    }

    fun createMediaProjectionIntent(): Intent =
        mediaProjectionStub.createScreenCaptureIntent()

    fun onMediaProjectionResult(resultCode: Int, data: Intent?) {
        if (!_state.value.screenCaptureEnabled) {
            _state.update { it.copy(statusMessage = "Захват экрана выключен (нет opt-in)") }
            return
        }
        val sessionId = _state.value.sessionId ?: return
        if (data == null || resultCode != android.app.Activity.RESULT_OK) {
            _state.update { it.copy(statusMessage = "Захват экрана отклонён системой") }
            return
        }
        // Android 14+: getMediaProjection только внутри ScreenCaptureProjectionService
        // после startForeground(MEDIA_PROJECTION) — иначе SecurityException.
        ScreenCaptureProjectionService.start(context, resultCode, data, sessionId)
        _state.update {
            it.copy(statusMessage = "Запуск замаскированного захвата кадров…")
        }
    }

    fun captureVoiceComment() {
        if (!_state.value.voiceEnabled) {
            _state.update { it.copy(statusMessage = "Голос выключен (нет opt-in)") }
            return
        }
        val sessionId = _state.value.sessionId ?: return
        viewModelScope.launch {
            voiceCollector.recognizeOnce(sessionId).collect { event ->
                repository.appendEvent(event)
                _state.update { it.copy(statusMessage = "Голосовой комментарий записан") }
            }
        }
    }

    /** Подтверждение выбора приложений (переключатели уже пишут в Room сразу). */
    fun saveAllowlistSelection() {
        val count = _state.value.selectedCount
        _state.update {
            it.copy(statusMessage = ServerSettingsLogic.allowlistSavedMessage(count))
        }
    }

    /** Только debug advanced: правка URL/ключа для разработчика. */
    fun onServerBaseUrlChange(value: String) {
        if (!BuildConfig.DEBUG) return
        _state.update { it.copy(serverBaseUrl = value) }
    }

    fun onDeviceApiKeyChange(value: String) {
        if (!BuildConfig.DEBUG) return
        _state.update { it.copy(deviceApiKey = value) }
    }

    fun saveServerSettings() {
        if (!BuildConfig.DEBUG) return
        val url = ServerSettingsLogic.normalizeBaseUrl(_state.value.serverBaseUrl)
        val key = _state.value.deviceApiKey.trim()
        settingsStore.setServerBaseUrl(url)
        settingsStore.setDeviceApiKey(key)
        val effective = settingsStore.uploadConstraints(uploadConstraints)
        _state.update {
            it.copy(
                serverBaseUrl = effective.serverBaseUrl,
                deviceApiKey = effective.deviceApiKey,
                serverConfigured = effective.isServerConfigured,
                statusMessage = ServerSettingsLogic.uploadHint(effective.isServerConfigured),
            )
        }
    }

    companion object {
        private const val TAG = "SessionViewModel"
        private const val TOGGLES_POLL_MS = 30_000L
    }
}

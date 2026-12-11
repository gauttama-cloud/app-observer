package ru.gauttama.appobserver.ui

import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ru.gauttama.appobserver.apps.InstalledAppsCatalog
import ru.gauttama.appobserver.apps.LaunchableApp
import ru.gauttama.appobserver.collector.accessibility.AccessibilitySessionBridge
import ru.gauttama.appobserver.collector.screen.MediaProjectionStub
import ru.gauttama.appobserver.collector.voice.VoiceCommentCollector
import ru.gauttama.appobserver.config.RemoteConfigClient
import ru.gauttama.appobserver.core.model.UploadConstraints
import ru.gauttama.appobserver.core.storage.AllowlistRepository
import ru.gauttama.appobserver.core.storage.EventRepository
import ru.gauttama.appobserver.device.DevicePowerHints
import ru.gauttama.appobserver.export.SessionExporter
import ru.gauttama.appobserver.privacy.ConsentStore
import ru.gauttama.appobserver.privacy.DeviceIdentity
import ru.gauttama.appobserver.session.SessionRecordingService
import ru.gauttama.appobserver.upload.SessionUploadWorker
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.inject.Inject

data class SessionUiState(
    val isRecording: Boolean = false,
    val sessionId: String? = null,
    val apps: List<LaunchableApp> = emptyList(),
    val allowlist: Set<String> = emptySet(),
    val allowlistLabels: Map<String, String> = emptyMap(),
    val searchQuery: String = "",
    val statusMessage: String = "Нужно согласие и allowlist приложений",
    val eventCount: Int = 0,
    val consentGranted: Boolean = false,
    val screenCaptureEnabled: Boolean = false,
    val voiceEnabled: Boolean = false,
    val showConsent: Boolean = true,
    val showDeviceHints: Boolean = false,
    val serverConfigured: Boolean = false,
    val batteryOptimizationsIgnored: Boolean = true,
) {
    val filteredApps: List<LaunchableApp>
        get() {
            val q = searchQuery.trim().lowercase()
            if (q.isEmpty()) return apps
            return apps.filter {
                it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q)
            }
        }

    val selectedAppsSummary: String
        get() {
            if (allowlist.isEmpty()) return "не выбрано (сбор выключен)"
            return allowlist
                .map { pkg -> allowlistLabels[pkg]?.takeIf { it.isNotBlank() } ?: pkg }
                .sorted()
                .joinToString(", ")
        }
}

@HiltViewModel
class SessionViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: EventRepository,
    private val allowlistRepository: AllowlistRepository,
    private val appsCatalog: InstalledAppsCatalog,
    private val voiceCollector: VoiceCommentCollector,
    private val mediaProjectionStub: MediaProjectionStub,
    private val consentStore: ConsentStore,
    private val deviceIdentity: DeviceIdentity,
    private val uploadConstraints: UploadConstraints,
    private val remoteConfigClient: RemoteConfigClient,
    private val sessionExporter: SessionExporter,
) : ViewModel() {

    private val _state = MutableStateFlow(
        SessionUiState(
            serverConfigured = uploadConstraints.isServerConfigured,
            batteryOptimizationsIgnored = DevicePowerHints.isIgnoringBatteryOptimizations(context),
        ),
    )
    val state: StateFlow<SessionUiState> = _state.asStateFlow()

    val allowlistFlow = allowlistRepository.observeAllowlist()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        refreshConsent()
        refreshBatteryStatus()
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
    }

    private fun statusFor(
        consent: Boolean,
        allowlist: Set<String>,
        recording: Boolean,
        sessionId: String?,
        eventCount: Int,
    ): String {
        if (!consent) return "Нужно явное согласие перед сбором событий."
        if (allowlist.isEmpty()) return "Allowlist пуст — события не собираются. Выберите приложения."
        val targets = allowlist.joinToString(", ")
        return if (recording) {
            "Сессия $sessionId · цели: $targets · событий: $eventCount"
        } else {
            "Цели: $targets. Можно запустить сессию."
        }
    }

    fun refreshConsent() {
        val consent = consentStore.read()
        _state.update {
            val granted = consent.journalConsentGranted
            it.copy(
                consentGranted = granted,
                screenCaptureEnabled = consent.screenCaptureOptIn,
                voiceEnabled = consent.voiceOptIn,
                showConsent = !granted,
                // После согласия сразу показываем подсказки Realme/Android 14.
                showDeviceHints = granted && it.showDeviceHints,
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

    fun refreshBatteryStatus() {
        _state.update {
            it.copy(
                batteryOptimizationsIgnored = DevicePowerHints.isIgnoringBatteryOptimizations(context),
            )
        }
    }

    fun dismissDeviceHints() {
        _state.update { it.copy(showDeviceHints = false) }
    }

    fun grantConsentForSkeleton() {
        consentStore.grantJournalConsent()
        consentStore.setScreenCaptureOptIn(false)
        consentStore.setVoiceOptIn(false)
        refreshConsent()
        refreshBatteryStatus()
        _state.update { it.copy(showConsent = false, showDeviceHints = true) }
    }

    fun revokeConsentAndDelete() {
        viewModelScope.launch {
            if (_state.value.isRecording) {
                SessionRecordingService.stop(context)
            }
            repository.deleteAllLocalData()
            allowlistRepository.clear()
            consentStore.revokeAll()
            deviceIdentity.clear()
            mediaProjectionStub.stop()
            AccessibilitySessionBridge.publishAllowlist(emptySet())
            _state.update {
                SessionUiState(
                    apps = it.apps,
                    showConsent = true,
                    showDeviceHints = false,
                    serverConfigured = uploadConstraints.isServerConfigured,
                    batteryOptimizationsIgnored =
                        DevicePowerHints.isIgnoringBatteryOptimizations(context),
                    statusMessage = "Согласие отозвано, локальные данные и allowlist удалены.",
                )
            }
        }
    }

    fun refreshInstalledApps() {
        val apps = appsCatalog.listLaunchableApps()
        _state.update { it.copy(apps = apps) }
    }

    fun onSearchQueryChange(query: String) {
        _state.update { it.copy(searchQuery = query) }
    }

    fun toggleApp(packageName: String, label: String, selected: Boolean) {
        viewModelScope.launch {
            allowlistRepository.toggleLocal(packageName, label, selected)
        }
    }

    fun startSession() {
        if (!_state.value.consentGranted) {
            _state.update { it.copy(statusMessage = "Сначала дайте согласие") }
            return
        }
        val allowlist = _state.value.allowlist
        if (allowlist.isEmpty()) {
            _state.update { it.copy(statusMessage = "Allowlist пуст — выберите хотя бы одно приложение") }
            return
        }
        val sessionId = UUID.randomUUID().toString()
        SessionRecordingService.start(context, sessionId, allowlist.toList())
        _state.update {
            it.copy(
                isRecording = true,
                sessionId = sessionId,
                eventCount = 0,
                statusMessage = statusFor(true, allowlist, true, sessionId, 0),
            )
        }
        viewModelScope.launch {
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
        mediaProjectionStub.stop()
        val uploadHint = if (uploadConstraints.isServerConfigured) {
            "Выгрузка по сети поставлена в очередь."
        } else {
            "Сервер не настроен — события в буфере. Используйте «Экспорт сессии»."
        }
        _state.update {
            it.copy(
                isRecording = false,
                statusMessage = "Сессия остановлена. Цели: ${it.selectedAppsSummary}. $uploadHint",
            )
        }
        if (sessionId != null) {
            enqueueUpload(sessionId)
        }
    }

    /** Share JSON журнала (уже замаскированного) для проверки без сервера. */
    fun exportSessionAsync(onReady: (Intent?) -> Unit) {
        val sessionId = _state.value.sessionId
        if (sessionId == null) {
            _state.update { it.copy(statusMessage = "Нет сессии для экспорта") }
            onReady(null)
            return
        }
        viewModelScope.launch {
            val events = repository.listEvents(sessionId)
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
        if (mediaProjectionStub.onPermissionResult(resultCode, data)) {
            viewModelScope.launch {
                repository.appendEvent(mediaProjectionStub.startedEvent(sessionId))
            }
            _state.update { it.copy(statusMessage = "MediaProjection: разовое согласие системы получено") }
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

    private fun enqueueUpload(sessionId: String) {
        if (!uploadConstraints.isServerConfigured) {
            Log.i(TAG, "Сервер не настроен — сетевая выгрузка не ставится, буфер сохранён")
            return
        }
        val networkType = if (uploadConstraints.requireWifiOnly) {
            NetworkType.UNMETERED
        } else {
            NetworkType.CONNECTED
        }
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(networkType)
            .setRequiresCharging(uploadConstraints.requireCharging)
            .build()

        val request = OneTimeWorkRequestBuilder<SessionUploadWorker>()
            .setInputData(
                workDataOf(
                    SessionUploadWorker.KEY_SESSION_ID to sessionId,
                    SessionUploadWorker.KEY_DEVICE_TOKEN to deviceIdentity.hashedDeviceToken(),
                    SessionUploadWorker.KEY_GZIP to uploadConstraints.gzip,
                ),
            )
            .setConstraints(constraints)
            .setBackoffCriteria(
                BackoffPolicy.EXPONENTIAL,
                uploadConstraints.initialBackoffSeconds,
                TimeUnit.SECONDS,
            )
            .build()

        WorkManager.getInstance(context).enqueueUniqueWork(
            "upload-$sessionId",
            ExistingWorkPolicy.KEEP,
            request,
        )
    }

    companion object {
        private const val TAG = "SessionViewModel"
    }
}

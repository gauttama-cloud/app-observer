package ru.gauttama.appobserver.ui

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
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
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ru.gauttama.appobserver.collector.screen.MediaProjectionStub
import ru.gauttama.appobserver.collector.voice.VoiceCommentCollector
import ru.gauttama.appobserver.core.model.UploadConstraints
import ru.gauttama.appobserver.core.storage.EventRepository
import ru.gauttama.appobserver.privacy.ConsentStore
import ru.gauttama.appobserver.privacy.DeviceIdentity
import ru.gauttama.appobserver.session.SessionRecordingService
import ru.gauttama.appobserver.upload.SessionUploadWorker
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.inject.Inject

data class InstalledApp(
    val packageName: String,
    val label: String,
)

data class SessionUiState(
    val isRecording: Boolean = false,
    val sessionId: String? = null,
    val targetPackage: String? = null,
    val apps: List<InstalledApp> = emptyList(),
    val statusMessage: String = "Нужно согласие, затем выберите приложение и нажмите «Старт»",
    val eventCount: Int = 0,
    val consentGranted: Boolean = false,
    val screenCaptureEnabled: Boolean = false,
    val voiceEnabled: Boolean = false,
    val showConsent: Boolean = true,
)

@HiltViewModel
class SessionViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: EventRepository,
    private val voiceCollector: VoiceCommentCollector,
    private val mediaProjectionStub: MediaProjectionStub,
    private val consentStore: ConsentStore,
    private val deviceIdentity: DeviceIdentity,
    private val uploadConstraints: UploadConstraints,
) : ViewModel() {

    private val _state = MutableStateFlow(SessionUiState())
    val state: StateFlow<SessionUiState> = _state.asStateFlow()

    init {
        refreshConsent()
        refreshInstalledApps()
    }

    fun refreshConsent() {
        val consent = consentStore.read()
        _state.update {
            it.copy(
                consentGranted = consent.journalConsentGranted,
                screenCaptureEnabled = consent.screenCaptureOptIn,
                voiceEnabled = consent.voiceOptIn,
                showConsent = !consent.journalConsentGranted,
                statusMessage = if (consent.journalConsentGranted) {
                    "Согласие получено. Выберите целевое приложение."
                } else {
                    "Нужно явное согласие перед сбором событий."
                },
            )
        }
    }

    fun grantConsentForSkeleton() {
        consentStore.grantJournalConsent()
        // экран/голос остаются выключенными
        consentStore.setScreenCaptureOptIn(false)
        consentStore.setVoiceOptIn(false)
        refreshConsent()
    }

    fun revokeConsentAndDelete() {
        viewModelScope.launch {
            if (_state.value.isRecording) {
                SessionRecordingService.stop(context)
            }
            repository.deleteAllLocalData()
            consentStore.revokeAll()
            deviceIdentity.clear()
            mediaProjectionStub.stop()
            _state.update {
                SessionUiState(
                    apps = it.apps,
                    statusMessage = "Согласие отозвано, локальные данные удалены.",
                    showConsent = true,
                )
            }
        }
    }

    fun refreshInstalledApps() {
        val pm = context.packageManager
        val apps = pm.getInstalledApplications(PackageManager.GET_META_DATA)
            .filter { (it.flags and ApplicationInfo.FLAG_SYSTEM) == 0 }
            .map {
                InstalledApp(
                    packageName = it.packageName,
                    label = pm.getApplicationLabel(it).toString(),
                )
            }
            .sortedBy { it.label.lowercase() }
        _state.update { it.copy(apps = apps) }
    }

    fun selectTarget(packageName: String) {
        _state.update { it.copy(targetPackage = packageName) }
    }

    fun startSession() {
        if (!_state.value.consentGranted) {
            _state.update { it.copy(statusMessage = "Сначала дайте согласие") }
            return
        }
        val target = _state.value.targetPackage
        if (target.isNullOrBlank()) {
            _state.update { it.copy(statusMessage = "Сначала выберите целевое приложение") }
            return
        }
        val sessionId = UUID.randomUUID().toString()
        SessionRecordingService.start(context, sessionId, target)
        _state.update {
            it.copy(
                isRecording = true,
                sessionId = sessionId,
                statusMessage = "Сессия $sessionId (устройство ${deviceIdentity.hashedDeviceToken().take(8)}…)",
                eventCount = 0,
            )
        }
        viewModelScope.launch {
            repository.observeEvents(sessionId).collect { events ->
                _state.update { state -> state.copy(eventCount = events.size) }
            }
        }
    }

    fun stopSession() {
        val sessionId = _state.value.sessionId
        SessionRecordingService.stop(context)
        mediaProjectionStub.stop()
        _state.update {
            it.copy(
                isRecording = false,
                statusMessage = "Сессия остановлена. Выгрузка по сети (Wi‑Fi предпочтителен, mobile с лимитом МБ).",
            )
        }
        if (sessionId != null) {
            enqueueUpload(sessionId)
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
        // По умолчанию любая сеть; Wi‑Fi-only только если явно включено.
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
}

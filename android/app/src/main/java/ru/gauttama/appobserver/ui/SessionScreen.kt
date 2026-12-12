package ru.gauttama.appobserver.ui

import android.Manifest
import android.graphics.Bitmap
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import ru.gauttama.appobserver.BuildConfig
import ru.gauttama.appobserver.apps.LaunchableApp
import ru.gauttama.appobserver.core.model.DiagnosticsUiLogic
import ru.gauttama.appobserver.core.model.ServerSettingsLogic
import ru.gauttama.appobserver.core.model.SessionControlsLogic
import ru.gauttama.appobserver.device.DevicePowerHints
import ru.gauttama.appobserver.session.SessionRecordingService
import ru.gauttama.appobserver.ui.theme.ObserverSemanticColors

/**
 * Главный экран: список установленных приложений — основной контент.
 * Статус службы и старт сессии — компактная шапка + блок «Диагностика».
 */
@Composable
fun SessionScreen(
    viewModel: SessionViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val mediaProjectionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        viewModel.onMediaProjectionResult(result.resultCode, result.data)
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { result ->
        viewModel.refreshServiceStatuses()
        // FGS старт даже если уведомления отказаны — диагностика покажет статус.
        viewModel.startSession()
        if (state.screenCaptureEnabled) {
            mediaProjectionLauncher.launch(viewModel.createMediaProjectionIntent())
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            viewModel.setVoiceFrustrationOptIn(true)
        } else {
            viewModel.setVoiceFrustrationOptIn(false)
        }
    }

    val pageScroll = rememberScrollState()
    Scaffold { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 12.dp)
                .verticalScroll(pageScroll),
        ) {
            if (state.maskingDisabledDebug) {
                Text(
                    text = "МАСКИРОВКА ВЫКЛЮЧЕНА — сырые данные только на телефоне, " +
                        "выгрузка на сервер ЗАБЛОКИРОВАНА. Включите тоггл сами, чтобы вернуть маску.",
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp, bottom = 4.dp)
                        .background(ObserverSemanticColors.WarningBanner, RoundedCornerShape(6.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    color = ObserverSemanticColors.OnWarningBanner,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                )
            }

            CompactSessionHeader(
                state = state,
                onStart = {
                    if (Build.VERSION.SDK_INT >= 33 &&
                        !SessionRecordingService.canPostNotifications(context)
                    ) {
                        permissionLauncher.launch(
                            arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                        )
                    } else {
                        viewModel.startSession()
                        if (state.screenCaptureEnabled) {
                            mediaProjectionLauncher.launch(viewModel.createMediaProjectionIntent())
                        }
                    }
                },
                onStop = viewModel::stopSession,
                onAccessibility = { DevicePowerHints.openAccessibilitySettings(context) },
                onFocusAppList = {
                    scope.launch {
                        pageScroll.animateScrollTo(pageScroll.maxValue)
                    }
                },
                onExport = {
                    viewModel.exportSessionAsync { intent ->
                        if (intent != null) context.startActivity(intent)
                    }
                },
                onAppDetails = { DevicePowerHints.openAppDetails(context) },
                onBattery = { DevicePowerHints.openBatteryOptimizationSettings(context) },
                onRevoke = viewModel::revokeConsentAndDelete,
            )

            DiagnosticsPanel(state = state)

            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
            // Сразу под диагностикой — иначе на узком экране тоггл уезжает за LazyColumn.
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        "Отключить маскировку (отладка)",
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (state.maskingDisabledDebug) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                    )
                    Text(
                        "По умолчанию маска ВКЛ. Сырьё только локально; выгрузка блокируется. " +
                            "Состояние сохраняется, пока не включите маску сами.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Switch(
                    checked = state.maskingDisabledDebug,
                    onCheckedChange = viewModel::setMaskingDisabledDebug,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text("ИИ-анализ статистики", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "По умолчанию выкл. При выключении данные не уходят в облачную модель.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Switch(
                    checked = state.aiAnalysisOptIn,
                    onCheckedChange = viewModel::setAiAnalysisOptIn,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text("Кадры экрана (замаскированные)", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "По умолчанию выкл. Пассивный MediaProjection: маска ПДн/цифр до сжатия, " +
                            "затем 360px / до 0.5 fps + кадры по жестам. Наблюдатель ничего не нажимает.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Switch(
                    checked = state.screenCaptureEnabled,
                    onCheckedChange = viewModel::setScreenCaptureOptIn,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text("Голосовой комментарий", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "По умолчанию выкл. Отдельный канал комментария (не триггер мата).",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Switch(
                    checked = state.voiceEnabled,
                    onCheckedChange = viewModel::setVoiceOptIn,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text("Голосовой триггер (мат)", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        if (state.voiceFrustrationAvailable) {
                            "On-device только. Текст и звук не сохраняются — только факт. " +
                                "По умолчанию выкл. Порог задержки UI: ${state.latencyThresholdMs} мс."
                        } else {
                            "On-device SpeechRecognizer недоступен на этом устройстве " +
                                "(облако не используется). Тумблер неактивен."
                        },
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Switch(
                    checked = state.voiceFrustrationEnabled,
                    enabled = state.voiceFrustrationAvailable,
                    onCheckedChange = { enable ->
                        if (enable) {
                            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        } else {
                            viewModel.setVoiceFrustrationOptIn(false)
                        }
                    },
                )
            }

            val setupFields = remember(BuildConfig.DEBUG) {
                ServerSettingsLogic.setupFields(isDebuggable = BuildConfig.DEBUG)
            }

            Text(
                "Какие приложения наблюдать",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(top = 4.dp),
            )
            Text(
                "Отметьте нужные и нажмите «Сохранить». Остальные приложения не записываются.",
                style = MaterialTheme.typography.bodySmall,
            )

            if (setupFields.showAppSearch) {
                OutlinedTextField(
                    value = state.searchQuery,
                    onValueChange = viewModel::onSearchQueryChange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    singleLine = true,
                    label = { Text("Поиск приложения") },
                )
            }

            Text(
                text = if (state.appsLoading) {
                    "Загрузка приложений…"
                } else {
                    "Приложения (${state.displayApps.size}) · выбрано ${state.selectedCount}"
                },
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.padding(vertical = 4.dp),
            )

            // Список приложений внутри verticalScroll родителя — без nested LazyColumn.
            if (state.appsLoading && state.apps.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 24.dp),
                ) {
                    state.displayApps.forEach { app ->
                        val checked = app.packageName in state.allowlist
                        AppAllowlistRow(
                            app = app,
                            checked = checked,
                            enabled = !state.isRecording,
                            onToggle = { selected ->
                                viewModel.toggleApp(app.packageName, app.label, selected)
                            },
                        )
                        HorizontalDivider()
                    }
                }
            }

            if (setupFields.showSaveAllowlistButton) {
                Button(
                    onClick = viewModel::saveAllowlistSelection,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                ) {
                    Text("Сохранить")
                }
            }

            if (setupFields.showAdvancedServerSection) {
                DebugServerAdvancedSection(
                    state = state,
                    showUrl = setupFields.showServerUrlField,
                    showKey = setupFields.showDeviceKeyField,
                    onUrlChange = viewModel::onServerBaseUrlChange,
                    onKeyChange = viewModel::onDeviceApiKeyChange,
                    onSave = viewModel::saveServerSettings,
                )
            }
        }
    }
}

@Composable
private fun DebugServerAdvancedSection(
    state: SessionUiState,
    showUrl: Boolean,
    showKey: Boolean,
    onUrlChange: (String) -> Unit,
    onKeyChange: (String) -> Unit,
    onSave: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant,
                shape = RoundedCornerShape(8.dp),
            )
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text("Продвинутые настройки (debug)", style = MaterialTheme.typography.titleSmall)
        Text(
            ServerSettingsLogic.uploadHint(state.serverConfigured),
            style = MaterialTheme.typography.bodySmall,
        )
        if (showUrl) {
            OutlinedTextField(
                value = state.serverBaseUrl,
                onValueChange = onUrlChange,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("URL сервера (debug)") },
            )
        }
        if (showKey) {
            OutlinedTextField(
                value = state.deviceApiKey,
                onValueChange = onKeyChange,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("Ключ устройства (debug)") },
            )
        }
        OutlinedButton(onClick = onSave, modifier = Modifier.fillMaxWidth()) {
            Text("Сохранить сервер (debug)")
        }
    }
}

@Composable
private fun DiagnosticsPanel(state: SessionUiState) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant,
                shape = RoundedCornerShape(8.dp),
            )
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text("Диагностика", style = MaterialTheme.typography.labelLarge)
        Text(
            "маскировка: ${if (state.maskingDisabledDebug) "ВЫКЛ (debug, upload blocked)" else "вкл"}",
            style = MaterialTheme.typography.bodySmall,
            color = if (state.maskingDisabledDebug) {
                MaterialTheme.colorScheme.error
            } else {
                MaterialTheme.colorScheme.onSurface
            },
            fontWeight = if (state.maskingDisabledDebug) FontWeight.Bold else FontWeight.Normal,
        )
        Text(
            "служба в настройках: ${DiagnosticsUiLogic.yesNo(state.accessibilityEnabled)}",
            style = MaterialTheme.typography.bodySmall,
        )
        Text(
            "служба подключена: ${DiagnosticsUiLogic.yesNo(state.serviceConnected)}",
            style = MaterialTheme.typography.bodySmall,
        )
        Text(
            "уведомления: ${DiagnosticsUiLogic.yesNo(state.notificationsGranted)}",
            style = MaterialTheme.typography.bodySmall,
        )
        Text(
            "выбрано приложений: ${state.selectedCount}",
            style = MaterialTheme.typography.bodySmall,
        )
        Text(
            "allowlist→service: ${DiagnosticsUiLogic.yesNo(state.allowlistAppliedToService)}",
            style = MaterialTheme.typography.bodySmall,
        )
        Text(
            "событий: ${state.eventCount} (emit ${state.bridgeEventsEmitted}, " +
                "seen ${state.bridgeEventsSeen}, skip ${state.bridgeEventsSkipped})",
            style = MaterialTheme.typography.bodySmall,
        )
        Text(
            "последнее событие: ${
                DiagnosticsUiLogic.formatLastEventAt(
                    state.lastEventAtMs,
                    System.currentTimeMillis(),
                )
            }" + (state.lastEventType?.let { " · $it" } ?: ""),
            style = MaterialTheme.typography.bodySmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            "seen pkg: ${state.lastSeenPackage ?: "—"}",
            style = MaterialTheme.typography.bodySmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            "skip: ${state.lastSkippedPackage ?: "—"}" +
                (state.lastSkipReason?.let { " ($it)" } ?: ""),
            style = MaterialTheme.typography.bodySmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            "latency порог: ${state.latencyThresholdMs} мс · voice_frustration: " +
                DiagnosticsUiLogic.yesNo(state.voiceFrustrationEnabled) +
                if (state.voiceFrustrationAvailable) "" else " (on-device н/д)",
            style = MaterialTheme.typography.bodySmall,
        )
        Text(
            "сервер: ${
                if (state.serverConfigured) state.serverBaseUrl.ifBlank { "задан" } else "выгрузка выкл"
            }",
            style = MaterialTheme.typography.bodySmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            "статус сессии: ${
                DiagnosticsUiLogic.sessionStatus(state.isRecording, state.sessionId)
            }",
            style = MaterialTheme.typography.bodySmall,
        )
        Text(
            "ошибка: ${DiagnosticsUiLogic.errorLine(state.lastError)}",
            style = MaterialTheme.typography.bodySmall,
            color = if (state.lastError.isNullOrBlank()) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.error
            },
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun CompactSessionHeader(
    state: SessionUiState,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onAccessibility: () -> Unit,
    onFocusAppList: () -> Unit,
    onExport: () -> Unit,
    onAppDetails: () -> Unit,
    onBattery: () -> Unit,
    onRevoke: () -> Unit,
) {
    val controls = state.controls
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp, bottom = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text("app-observer", style = MaterialTheme.typography.titleLarge)
        Text(
            text = buildString {
                append(
                    if (state.accessibilityEnabled) {
                        "Accessibility: вкл"
                    } else {
                        "Accessibility: выкл"
                    },
                )
                append(" · ")
                append(
                    if (state.isRecording) {
                        "сессия · событий ${state.eventCount}"
                    } else {
                        "сессия: стоп"
                    },
                )
                if (!state.batteryOptimizationsIgnored) {
                    append(" · батарея: ограничена")
                }
            },
            style = MaterialTheme.typography.bodySmall,
            color = if (state.accessibilityEnabled) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.error
            },
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = state.statusMessage,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        val sessionButtonColors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant,
            disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Button(
                onClick = onStart,
                enabled = controls.startEnabled,
                colors = sessionButtonColors,
                modifier = Modifier.semantics {
                    contentDescription = if (controls.startEnabled) {
                        "Старт"
                    } else {
                        controls.startHintMessage ?: "Старт недоступен"
                    }
                },
            ) { Text("Старт") }
            Button(
                onClick = onStop,
                enabled = controls.stopEnabled,
                colors = sessionButtonColors,
                modifier = Modifier.semantics {
                    contentDescription = if (controls.stopEnabled) {
                        "Стоп"
                    } else if (controls.startBlockReason ==
                        SessionControlsLogic.StartBlockReason.EMPTY_ALLOWLIST
                    ) {
                        "Сначала выберите приложения"
                    } else {
                        "Стоп недоступен"
                    }
                },
            ) { Text("Стоп") }
            TextButton(onClick = onAccessibility) { Text("A11y") }
            TextButton(
                onClick = onExport,
                enabled = state.sessionId != null,
            ) { Text("Экспорт") }
        }

        controls.startHintMessage?.let { hint ->
            Text(
                text = hint,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp),
            )
            when (controls.startHintAction) {
                SessionControlsLogic.StartHintAction.OPEN_ACCESSIBILITY -> {
                    OutlinedButton(
                        onClick = onAccessibility,
                        modifier = Modifier.padding(top = 2.dp),
                    ) {
                        Text(controls.startHintActionLabel ?: "Спец. возможности")
                    }
                }
                SessionControlsLogic.StartHintAction.FOCUS_APP_LIST -> {
                    OutlinedButton(
                        onClick = onFocusAppList,
                        modifier = Modifier.padding(top = 2.dp),
                    ) {
                        Text(controls.startHintActionLabel ?: "К списку приложений")
                    }
                }
                SessionControlsLogic.StartHintAction.NONE -> Unit
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(onClick = onAppDetails) { Text("Ограничения") }
            TextButton(onClick = onBattery) { Text("Батарея") }
            TextButton(onClick = onRevoke) { Text("Отозвать") }
        }
    }
}

@Composable
private fun AppAllowlistRow(
    app: LaunchableApp,
    checked: Boolean,
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { onToggle(!checked) }
            .padding(vertical = 8.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppIcon(bitmap = app.icon)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = app.label,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = app.packageName,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onToggle,
            enabled = enabled,
        )
    }
}

@Composable
private fun AppIcon(bitmap: Bitmap?) {
    val image = remember(bitmap) { bitmap?.asImageBitmap() }
    if (image != null) {
        Image(
            bitmap = image,
            contentDescription = null,
            modifier = Modifier.size(40.dp),
        )
    } else {
        Box(
            modifier = Modifier
                .size(40.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text("?", style = MaterialTheme.typography.titleMedium)
        }
    }
}

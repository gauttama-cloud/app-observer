package ru.gauttama.appobserver.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ru.gauttama.appobserver.device.DevicePowerHints

@Composable
fun SessionScreen(
    viewModel: SessionViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val mediaProjectionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        viewModel.onMediaProjectionResult(result.resultCode, result.data)
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { }

    Scaffold { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(text = "app-observer", style = MaterialTheme.typography.headlineMedium)
            Text(
                text = "Сбор только из выбранных приложений (allowlist). Пустой список = тишина.",
                style = MaterialTheme.typography.bodyMedium,
            )

            Text(
                text = "События: ${state.eventCount}",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = "Цели (${state.allowlist.size}): ${state.selectedAppsSummary}",
                style = MaterialTheme.typography.labelLarge,
            )
            Text(
                text = if (state.batteryOptimizationsIgnored) {
                    "Батарея: оптимизация выкл. ✓"
                } else {
                    "Батарея: оптимизация вкл. — Realme может убить сервис"
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (state.batteryOptimizationsIgnored) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.error
                },
            )
            Text(
                text = if (state.serverConfigured) {
                    "Сервер: настроен"
                } else {
                    "Сервер: не настроен (буфер локальный + экспорт)"
                },
                style = MaterialTheme.typography.bodySmall,
            )
            Text(text = state.statusMessage, style = MaterialTheme.typography.bodySmall)

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        val permissions = buildList {
                            if (Build.VERSION.SDK_INT >= 33) {
                                add(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        }
                        if (permissions.isNotEmpty()) {
                            permissionLauncher.launch(permissions.toTypedArray())
                        }
                        viewModel.startSession()
                    },
                    enabled = state.consentGranted && !state.isRecording && state.allowlist.isNotEmpty(),
                ) { Text("Старт") }
                Button(
                    onClick = viewModel::stopSession,
                    enabled = state.isRecording,
                ) { Text("Стоп") }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { DevicePowerHints.openAccessibilitySettings(context) },
                ) { Text("Accessibility") }
                OutlinedButton(
                    onClick = {
                        viewModel.exportSessionAsync { intent ->
                            if (intent != null) {
                                context.startActivity(intent)
                            }
                        }
                    },
                    enabled = state.sessionId != null,
                ) { Text("Экспорт сессии") }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { DevicePowerHints.openAppDetails(context) }) {
                    Text("Приложение / ограничения")
                }
                OutlinedButton(
                    onClick = { DevicePowerHints.openBatteryOptimizationSettings(context) },
                ) { Text("Батарея") }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        mediaProjectionLauncher.launch(viewModel.createMediaProjectionIntent())
                    },
                    enabled = state.isRecording && state.screenCaptureEnabled,
                ) { Text("Экран (opt-in)") }
                OutlinedButton(
                    onClick = viewModel::captureVoiceComment,
                    enabled = state.isRecording && state.voiceEnabled,
                ) { Text("Голос (opt-in)") }
            }

            OutlinedButton(onClick = viewModel::revokeConsentAndDelete) {
                Text("Отозвать согласие / удалить данные")
            }

            HorizontalDivider()
            Text("Целевые приложения", style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(
                value = state.searchQuery,
                onValueChange = viewModel::onSearchQueryChange,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("Поиск") },
            )
            Spacer(Modifier.height(4.dp))
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                items(state.filteredApps, key = { it.packageName }) { app ->
                    val checked = app.packageName in state.allowlist
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !state.isRecording) {
                                viewModel.toggleApp(app.packageName, app.label, !checked)
                            }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = checked,
                            onCheckedChange = { selected ->
                                if (!state.isRecording) {
                                    viewModel.toggleApp(app.packageName, app.label, selected)
                                }
                            },
                            enabled = !state.isRecording,
                        )
                        Column(modifier = Modifier.padding(start = 4.dp)) {
                            Text(app.label, style = MaterialTheme.typography.bodyLarge)
                            Text(app.packageName, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    HorizontalDivider()
                }
            }
        }
    }
}

package ru.gauttama.appobserver.ui

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle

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
    ) { /* результат не блокирует каркас */ }

    Scaffold { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(text = "app-observer", style = MaterialTheme.typography.headlineMedium)
            Text(
                text = "Наблюдение только после явного согласия. Экран и голос выключены по умолчанию.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(text = state.statusMessage, style = MaterialTheme.typography.bodySmall)
            if (state.sessionId != null) {
                Text(
                    text = "Сессия: ${state.sessionId} · событий: ${state.eventCount}",
                    style = MaterialTheme.typography.labelMedium,
                )
            }
            if (state.targetPackage != null) {
                Text(
                    text = "Цель: ${state.targetPackage}",
                    style = MaterialTheme.typography.labelLarge,
                )
            }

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
                    enabled = state.consentGranted && !state.isRecording,
                ) {
                    Text("Старт")
                }
                Button(
                    onClick = viewModel::stopSession,
                    enabled = state.isRecording,
                ) {
                    Text("Стоп")
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                    },
                ) {
                    Text("Accessibility")
                }
                OutlinedButton(
                    onClick = {
                        mediaProjectionLauncher.launch(viewModel.createMediaProjectionIntent())
                    },
                    enabled = state.isRecording && state.screenCaptureEnabled,
                ) {
                    Text("Экран (opt-in)")
                }
                OutlinedButton(
                    onClick = viewModel::captureVoiceComment,
                    enabled = state.isRecording && state.voiceEnabled,
                ) {
                    Text("Голос (opt-in)")
                }
            }

            if (!state.consentGranted) {
                Text(
                    text = "Нужно согласие на сбор событий. Откройте экран согласия.",
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedButton(onClick = viewModel::grantConsentForSkeleton) {
                    Text("Дать согласие (каркас)")
                }
                OutlinedButton(onClick = viewModel::revokeConsentAndDelete) {
                    Text("Отозвать и удалить данные")
                }
            } else {
                OutlinedButton(onClick = viewModel::revokeConsentAndDelete) {
                    Text("Отозвать согласие / удалить данные")
                }
            }

            HorizontalDivider()
            Text(text = "Целевое приложение", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                items(state.apps, key = { it.packageName }) { app ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !state.isRecording) {
                                viewModel.selectTarget(app.packageName)
                            }
                            .padding(vertical = 10.dp),
                    ) {
                        Text(app.label, style = MaterialTheme.typography.bodyLarge)
                        Text(app.packageName, style = MaterialTheme.typography.bodySmall)
                    }
                    HorizontalDivider()
                }
            }
        }
    }
}

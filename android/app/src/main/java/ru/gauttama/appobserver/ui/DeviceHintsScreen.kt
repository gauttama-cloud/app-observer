package ru.gauttama.appobserver.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * Экран-подсказка для Realme C75 / Realme UI 5 (Android 14) и схожих OEM:
 * Restricted settings + батарея/автозапуск. Без обязательного runtime-запроса
 * REQUEST_IGNORE_BATTERY_OPTIMIZATIONS — только ссылки в системные настройки.
 */
@Composable
fun DeviceHintsScreen(
    batteryOptimizationsIgnored: Boolean,
    onOpenAppDetails: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onOpenAccessibility: () -> Unit,
    onRefresh: () -> Unit,
    onContinue: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Настройка устройства", style = MaterialTheme.typography.headlineSmall)
        Text(
            "Проверено для Realme C75 (Android 14, Realme UI 5). " +
                "Без этих шагов Accessibility и фоновый журнал часто не работают.",
            style = MaterialTheme.typography.bodyMedium,
        )

        Text("1. Ограниченные настройки (Android 13+)", style = MaterialTheme.typography.titleMedium)
        Text(
            "APK не из магазина: система блокирует включение Accessibility. " +
                "Путь: Настройки → Приложения → app-observer → ⋮ (три точки) → " +
                "«Разрешить ограниченные настройки». Затем Спец. возможности.",
            style = MaterialTheme.typography.bodyMedium,
        )
        OutlinedButton(onClick = onOpenAppDetails, modifier = Modifier.fillMaxWidth()) {
            Text("Открыть карточку приложения")
        }

        Text("2. Батарея / автозапуск (Realme / ColorOS)", style = MaterialTheme.typography.titleMedium)
        Text(
            "Статус оптимизации батареи: " +
                if (batteryOptimizationsIgnored) {
                    "отключена для app-observer ✓"
                } else {
                    "включена — Realme может убить фоновый сервис"
                },
            style = MaterialTheme.typography.bodyMedium,
            color = if (batteryOptimizationsIgnored) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.error
            },
        )
        Text(
            "В карточке приложения / «Расход батареи»:\n" +
                "• отключить оптимизацию батареи для app-observer;\n" +
                "• разрешить автозапуск;\n" +
                "• «Разрешить фоновую активность» / не ограничивать в фоне.\n" +
                "Точные пункты зависят от Realme UI 5.",
            style = MaterialTheme.typography.bodyMedium,
        )
        OutlinedButton(onClick = onOpenBatterySettings, modifier = Modifier.fillMaxWidth()) {
            Text("Настройки оптимизации батареи")
        }
        OutlinedButton(onClick = onRefresh, modifier = Modifier.fillMaxWidth()) {
            Text("Обновить статус батареи")
        }

        Text("3. Accessibility", style = MaterialTheme.typography.titleMedium)
        Text(
            "После шага 1: Настройки → Спец. возможности → app-observer → включить.",
            style = MaterialTheme.typography.bodyMedium,
        )
        OutlinedButton(onClick = onOpenAccessibility, modifier = Modifier.fillMaxWidth()) {
            Text("Открыть Спец. возможности")
        }

        Button(onClick = onContinue, modifier = Modifier.fillMaxWidth()) {
            Text("Продолжить")
        }
    }
}

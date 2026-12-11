package ru.gauttama.appobserver.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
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
 * Экран явного информированного согласия.
 * Без согласия журнал не пишется; экран/голос — отдельные opt-in (выключены по умолчанию).
 */
@Composable
fun ConsentScreen(
    onAccept: () -> Unit,
    onDecline: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Согласие на наблюдение", style = MaterialTheme.typography.headlineSmall)
        Text(
            "app-observer собирает события интерфейса целевого приложения " +
                "(экраны, клики, тексты) через AccessibilityService и действия, " +
                "которые вы подтверждаете. Пароли и типичные ПДн маскируются до записи.",
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(
            "Постоянная запись экрана и микрофона не ведётся. " +
                "Захват экрана и голос включаются только отдельно и явно (сейчас выключены).",
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(
            "Данные буферизуются на устройстве и выгружаются пакетами при Wi‑Fi и зарядке " +
                "(настраивается). Вы можете отозвать согласие и удалить локальные данные.",
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(
            "Дистрибуция: из‑за политики Google Play в отношении AccessibilityService " +
                "приложение рассчитано на собственный канал / MDM, не на публичный Play.",
            style = MaterialTheme.typography.bodySmall,
        )
        Button(onClick = onAccept) { Text("Принимаю") }
        OutlinedButton(onClick = onDecline) { Text("Отклонить") }
    }
}

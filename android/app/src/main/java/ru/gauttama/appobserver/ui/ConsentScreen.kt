package ru.gauttama.appobserver.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * Экран явного информированного согласия.
 */
@Composable
fun ConsentScreen(
    selectedAppsSummary: String,
    aiAnalysisOptIn: Boolean,
    onAiAnalysisOptInChange: (Boolean) -> Unit,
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
            "app-observer собирает события интерфейса только выбранных целевых приложений " +
                "через AccessibilityService. Остальные пакеты полностью игнорируются " +
                "(не пишутся в журнал и не обрабатываются). " +
                "Постоянная запись экрана и микрофона не ведётся — только отдельный явный opt-in.",
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(
            "Сейчас в allowlist: $selectedAppsSummary. " +
                "Пустой список означает, что сбор выключен, пока вы не отметите приложения после согласия.",
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(
            "Маскирование на устройстве до сохранения: все цифры заменяются на «#»; " +
                "email, телефоны, ФИО, адреса, карты, токены/пароли и параметры URL маскируются.",
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(
            "Данные буферизуются локально и выгружаются пакетами с gzip. " +
                "Допускается любая сеть; Wi‑Fi предпочтителен; на mobile — дневной лимит МБ. " +
                "Можно отозвать согласие и удалить локальные данные (включая allowlist).",
            style = MaterialTheme.typography.bodyMedium,
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                Text("ИИ-анализ статистики", style = MaterialTheme.typography.titleSmall)
                Text(
                    "Облачный анализ уже замаскированных агрегатов. По умолчанию выключен. " +
                        "При выключенном тумблере данные этой учётной записи в модель не отправляются.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Switch(
                checked = aiAnalysisOptIn,
                onCheckedChange = onAiAnalysisOptInChange,
            )
        }

        Text(
            "Дистрибуция: из‑за политики Google Play в отношении AccessibilityService " +
                "приложение рассчитано на собственный канал / MDM, не на публичный Play.",
            style = MaterialTheme.typography.bodySmall,
        )
        Button(onClick = onAccept) { Text("Принимаю") }
        OutlinedButton(onClick = onDecline) { Text("Отклонить") }
    }
}

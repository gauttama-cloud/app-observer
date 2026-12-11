package ru.gauttama.appobserver.export

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import ru.gauttama.appobserver.core.model.ObserverEvent
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Экспорт замаскированного журнала сессии в JSON через Share-интент
 * (для отладки на устройстве без сервера).
 */
@Singleton
class SessionExporter @Inject constructor(
    private val json: Json,
) {
    fun createShareIntent(
        context: Context,
        sessionId: String,
        events: List<ObserverEvent>,
        allowlist: Set<String>,
        allowlistLabels: Map<String, String>,
    ): Intent {
        val payload = SessionExportDto(
            sessionId = sessionId,
            exportedAtMs = System.currentTimeMillis(),
            eventCount = events.size,
            allowlist = allowlist.sorted().map { pkg ->
                AllowlistEntryDto(
                    packageName = pkg,
                    label = allowlistLabels[pkg],
                )
            },
            events = events,
        )
        val text = json.encodeToString(payload)
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, "session-$sessionId.json")
        file.writeText(text, Charsets.UTF_8)

        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file,
        )
        return Intent(Intent.ACTION_SEND).apply {
            type = "application/json"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(
                Intent.EXTRA_SUBJECT,
                "app-observer session $sessionId (${events.size} events)",
            )
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }
}

@Serializable
data class SessionExportDto(
    val sessionId: String,
    val exportedAtMs: Long,
    val eventCount: Int,
    val allowlist: List<AllowlistEntryDto>,
    val events: List<ObserverEvent>,
)

@Serializable
data class AllowlistEntryDto(
    val packageName: String,
    val label: String? = null,
)

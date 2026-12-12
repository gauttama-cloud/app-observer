package ru.gauttama.appobserver.server.toggles

import kotlinx.serialization.Serializable
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.transactions.transaction
import org.jetbrains.exposed.sql.update
import ru.gauttama.appobserver.server.db.ObserverToggleAuditTable
import ru.gauttama.appobserver.server.db.ObserverTogglesTable

@Serializable
data class ObserverTogglesDto(
    val deviceToken: String = DEFAULT_DEVICE,
    val maskingEnabled: Boolean = true,
    val aiAnalysisOptIn: Boolean = false,
    val voiceOptIn: Boolean = false,
    val voiceFrustrationOptIn: Boolean = false,
    val screenCaptureOptIn: Boolean = false,
    val updatedAtMs: Long = 0L,
    val source: String = "default",
) {
    companion object {
        const val DEFAULT_DEVICE = "_default"
    }
}

@Serializable
data class ObserverTogglesPatch(
    val maskingEnabled: Boolean? = null,
    val aiAnalysisOptIn: Boolean? = null,
    val voiceOptIn: Boolean? = null,
    val voiceFrustrationOptIn: Boolean? = null,
    val screenCaptureOptIn: Boolean? = null,
    val updatedAtMs: Long,
    val source: String,
)

object ObserverTogglesRepository {
    fun getOrDefault(deviceToken: String): ObserverTogglesDto = transaction {
        read(deviceToken)
    }

    private fun read(deviceToken: String): ObserverTogglesDto {
        val key = deviceToken.ifBlank { ObserverTogglesDto.DEFAULT_DEVICE }
        val row = ObserverTogglesTable.selectAll()
            .where { ObserverTogglesTable.deviceToken eq key }
            .firstOrNull()
            ?: ObserverTogglesTable.selectAll()
                .where { ObserverTogglesTable.deviceToken eq ObserverTogglesDto.DEFAULT_DEVICE }
                .firstOrNull()
        return if (row == null) {
            ObserverTogglesDto(deviceToken = key)
        } else {
            ObserverTogglesDto(
                deviceToken = row[ObserverTogglesTable.deviceToken],
                maskingEnabled = row[ObserverTogglesTable.maskingEnabled],
                aiAnalysisOptIn = row[ObserverTogglesTable.aiAnalysisOptIn],
                voiceOptIn = row[ObserverTogglesTable.voiceOptIn],
                voiceFrustrationOptIn = row[ObserverTogglesTable.voiceFrustrationOptIn],
                screenCaptureOptIn = row[ObserverTogglesTable.screenCaptureOptIn],
                updatedAtMs = row[ObserverTogglesTable.updatedAtMs],
                source = row[ObserverTogglesTable.changeSource],
            )
        }
    }

    /**
     * LWW: принять [patch], только если `patch.updatedAtMs >=` текущего.
     * @return итоговое состояние (может остаться старое при проигрыше LWW).
     */
    fun applyPatch(deviceToken: String, patch: ObserverTogglesPatch): ObserverTogglesDto = transaction {
        val key = deviceToken.ifBlank { ObserverTogglesDto.DEFAULT_DEVICE }
        require(patch.source == "phone" || patch.source == "web") {
            "source must be phone|web"
        }
        val current = read(key)
        if (current.updatedAtMs > 0L && patch.updatedAtMs < current.updatedAtMs) {
            return@transaction current.copy(deviceToken = key)
        }
        val next = ObserverTogglesDto(
            deviceToken = key,
            maskingEnabled = patch.maskingEnabled ?: current.maskingEnabled,
            aiAnalysisOptIn = patch.aiAnalysisOptIn ?: current.aiAnalysisOptIn,
            voiceOptIn = patch.voiceOptIn ?: current.voiceOptIn,
            voiceFrustrationOptIn = patch.voiceFrustrationOptIn ?: current.voiceFrustrationOptIn,
            screenCaptureOptIn = patch.screenCaptureOptIn ?: current.screenCaptureOptIn,
            updatedAtMs = patch.updatedAtMs,
            source = patch.source,
        )
        val exists = ObserverTogglesTable.selectAll()
            .where { ObserverTogglesTable.deviceToken eq key }
            .count() > 0
        if (exists) {
            ObserverTogglesTable.update({ ObserverTogglesTable.deviceToken eq key }) {
                it[ObserverTogglesTable.maskingEnabled] = next.maskingEnabled
                it[ObserverTogglesTable.aiAnalysisOptIn] = next.aiAnalysisOptIn
                it[ObserverTogglesTable.voiceOptIn] = next.voiceOptIn
                it[ObserverTogglesTable.voiceFrustrationOptIn] = next.voiceFrustrationOptIn
                it[ObserverTogglesTable.screenCaptureOptIn] = next.screenCaptureOptIn
                it[ObserverTogglesTable.updatedAtMs] = next.updatedAtMs
                it[ObserverTogglesTable.changeSource] = next.source
            }
        } else {
            ObserverTogglesTable.insert {
                it[ObserverTogglesTable.deviceToken] = key
                it[ObserverTogglesTable.maskingEnabled] = next.maskingEnabled
                it[ObserverTogglesTable.aiAnalysisOptIn] = next.aiAnalysisOptIn
                it[ObserverTogglesTable.voiceOptIn] = next.voiceOptIn
                it[ObserverTogglesTable.voiceFrustrationOptIn] = next.voiceFrustrationOptIn
                it[ObserverTogglesTable.screenCaptureOptIn] = next.screenCaptureOptIn
                it[ObserverTogglesTable.updatedAtMs] = next.updatedAtMs
                it[ObserverTogglesTable.changeSource] = next.source
            }
        }
        ObserverToggleAuditTable.insert {
            it[ObserverToggleAuditTable.deviceToken] = key
            it[ObserverToggleAuditTable.changedAtMs] = next.updatedAtMs
            it[ObserverToggleAuditTable.changeSource] = next.source
            it[ObserverToggleAuditTable.payloadJson] =
                """{"maskingEnabled":${next.maskingEnabled},"aiAnalysisOptIn":${next.aiAnalysisOptIn},"voiceOptIn":${next.voiceOptIn},"voiceFrustrationOptIn":${next.voiceFrustrationOptIn},"screenCaptureOptIn":${next.screenCaptureOptIn}}"""
        }
        next
    }
}

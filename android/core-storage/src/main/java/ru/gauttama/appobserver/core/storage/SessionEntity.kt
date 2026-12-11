package ru.gauttama.appobserver.core.storage

import androidx.room.Entity
import androidx.room.PrimaryKey
import ru.gauttama.appobserver.core.model.SessionInfo
import ru.gauttama.appobserver.core.model.SessionStatus

@Entity(tableName = "sessions")
data class SessionEntity(
    @PrimaryKey val id: String,
    val targetPackage: String?,
    val startedAtMs: Long,
    val endedAtMs: Long?,
    val status: String,
    val aiAnalysisOptIn: Boolean = false,
) {
    fun toDomain(): SessionInfo = SessionInfo(
        id = id,
        targetPackage = targetPackage,
        startedAtMs = startedAtMs,
        endedAtMs = endedAtMs,
        status = SessionStatus.valueOf(status),
        aiAnalysisOptIn = aiAnalysisOptIn,
    )

    companion object {
        fun fromDomain(session: SessionInfo): SessionEntity = SessionEntity(
            id = session.id,
            targetPackage = session.targetPackage,
            startedAtMs = session.startedAtMs,
            endedAtMs = session.endedAtMs,
            status = session.status.name,
            aiAnalysisOptIn = session.aiAnalysisOptIn,
        )
    }
}

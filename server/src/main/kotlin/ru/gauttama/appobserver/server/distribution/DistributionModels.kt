package ru.gauttama.appobserver.server.distribution

import kotlinx.serialization.Serializable

@Serializable
data class ApkVersionDto(
    val id: String,
    val versionCode: Int,
    val versionName: String,
    val sha256: String,
    val fileName: String,
    val sizeBytes: Long,
    val releaseNotes: String? = null,
    val publishedAtMs: Long,
    val isLatest: Boolean,
)

@Serializable
data class PublishApkMeta(
    val versionCode: Int,
    val versionName: String,
    val releaseNotes: String? = null,
    val fileName: String = "app-observer-release.apk",
)

@Serializable
data class EmployeeDto(
    val id: String,
    /** Всегда замаскированный email. */
    val emailMasked: String,
    val invitePath: String,
    val createdAtMs: Long,
    val lastInviteSentAtMs: Long? = null,
    val active: Boolean,
)

@Serializable
data class CreateEmployeeRequest(
    val email: String,
)

@Serializable
data class CreateEmployeeResponse(
    val employee: EmployeeDto,
    /** Полный URL приглашения (для админа; не логировать email). */
    val inviteUrl: String,
)

@Serializable
data class InviteSendResult(
    val employeeId: String,
    val emailMasked: String,
    val sent: Boolean,
    val reason: String? = null,
)

@Serializable
data class InviteBatchRequest(
    val employeeIds: List<String>? = null,
)

@Serializable
data class InviteBatchResponse(
    val results: List<InviteSendResult>,
)

@Serializable
data class UpdateCheckResponse(
    val updateAvailable: Boolean,
    val latestVersionCode: Int? = null,
    val latestVersionName: String? = null,
    val downloadPath: String? = null,
    val sha256: String? = null,
    val releaseNotes: String? = null,
)

data class ApkVersionRecord(
    val id: String,
    val versionCode: Int,
    val versionName: String,
    val sha256: String,
    val fileName: String,
    val storageKey: String,
    val sizeBytes: Long,
    val releaseNotes: String?,
    val publishedAtMs: Long,
    val isLatest: Boolean,
)

data class EmployeeRecord(
    val id: String,
    val email: String,
    val inviteToken: String,
    val createdAtMs: Long,
    val lastInviteSentAtMs: Long?,
    val active: Boolean,
)

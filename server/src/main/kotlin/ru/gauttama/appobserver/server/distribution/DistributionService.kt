package ru.gauttama.appobserver.server.distribution

import org.slf4j.LoggerFactory
import ru.gauttama.appobserver.server.distribution.mail.MailMessage
import ru.gauttama.appobserver.server.distribution.mail.MailSender
import ru.gauttama.appobserver.server.distribution.messenger.ChatIdMasker
import ru.gauttama.appobserver.server.distribution.messenger.MessengerDocument
import ru.gauttama.appobserver.server.distribution.messenger.MessengerMessage
import ru.gauttama.appobserver.server.distribution.messenger.MessengerSender
import ru.gauttama.appobserver.server.distribution.messenger.DisabledMessengerSender
import ru.gauttama.appobserver.server.distribution.messenger.TelegramMessengerSender
import ru.gauttama.appobserver.server.distribution.qr.QrSvg
import ru.gauttama.appobserver.server.distribution.storage.ApkStorage
import java.io.InputStream

/**
 * Изолированная логика раздачи APK (версии, сотрудники, инвайты, обновления).
 * Готова к переносу на Spring без зависимости от Ktor routing.
 */
class DistributionService(
    private val versions: ApkVersionRepository = ApkVersionRepository(),
    private val employees: EmployeeRepository = EmployeeRepository(),
    private val storage: ApkStorage,
    private val mailSender: MailSender,
    private val publicBaseUrl: String,
    private val messengerSender: MessengerSender = DisabledMessengerSender(),
) {
    private val log = LoggerFactory.getLogger(DistributionService::class.java)

    fun publishApk(
        meta: PublishApkMeta,
        bytes: ByteArray,
        markLatest: Boolean = true,
    ): ApkVersionDto {
        require(bytes.isNotEmpty()) { "empty apk" }
        require(meta.versionCode > 0) { "versionCode must be > 0" }
        require(meta.versionName.isNotBlank()) { "versionName required" }
        val existing = versions.findByVersionCode(meta.versionCode)
        require(existing == null) { "versionCode ${meta.versionCode} already published" }

        val id = versions.newId()
        val storageKey = "v${meta.versionCode}/$id.apk"
        val stored = storage.store(storageKey, bytes)
        val record = ApkVersionRecord(
            id = id,
            versionCode = meta.versionCode,
            versionName = meta.versionName.trim(),
            sha256 = stored.sha256,
            fileName = meta.fileName.ifBlank { "app-observer-release.apk" },
            storageKey = stored.storageKey,
            sizeBytes = stored.sizeBytes,
            releaseNotes = meta.releaseNotes?.trim()?.takeIf { it.isNotEmpty() },
            publishedAtMs = System.currentTimeMillis(),
            isLatest = markLatest,
        )
        return versions.insert(record).toDto()
    }

    fun listVersions(): List<ApkVersionDto> = versions.list().map { it.toDto() }

    fun latest(): ApkVersionDto? = versions.findLatest()?.toDto()

    fun openApkStream(version: ApkVersionRecord): InputStream = storage.open(version.storageKey)

    fun findLatestRecord(): ApkVersionRecord? = versions.findLatest()

    fun findVersionByCode(versionCode: Int): ApkVersionRecord? = versions.findByVersionCode(versionCode)

    fun checkUpdate(currentVersionCode: Int): UpdateCheckResponse {
        val latest = versions.findLatest()
            ?: return UpdateCheckResponse(updateAvailable = false)
        if (latest.versionCode <= currentVersionCode) {
            return UpdateCheckResponse(
                updateAvailable = false,
                latestVersionCode = latest.versionCode,
                latestVersionName = latest.versionName,
            )
        }
        return UpdateCheckResponse(
            updateAvailable = true,
            latestVersionCode = latest.versionCode,
            latestVersionName = latest.versionName,
            downloadPath = "/apk/latest",
            sha256 = latest.sha256,
            releaseNotes = latest.releaseNotes,
        )
    }

    fun addEmployee(email: String, messengerChatId: String? = null): CreateEmployeeResponse {
        val record = employees.insert(email, messengerChatId = messengerChatId)
        log.info(
            "Employee registered {} messenger={}",
            EmailMasker.mask(record.email),
            ChatIdMasker.mask(record.messengerChatId),
        )
        return CreateEmployeeResponse(
            employee = record.toDto(),
            inviteUrl = inviteUrl(record.inviteToken),
        )
    }

    fun listEmployees(): List<EmployeeDto> = employees.list().map { it.toDto() }

    fun deactivateEmployee(id: String): Boolean {
        val ok = employees.deactivate(id)
        if (ok) log.info("Employee deactivated id={}", id)
        return ok
    }

    fun setMessengerChatId(employeeId: String, chatId: String): EmployeeDto? {
        val updated = employees.setMessengerChatId(employeeId, chatId) ?: return null
        log.info(
            "Employee messenger chat set id={} chat={}",
            employeeId,
            ChatIdMasker.mask(updated.messengerChatId),
        )
        return updated.toDto()
    }

    fun findActiveByInviteToken(token: String): EmployeeRecord? = employees.findByToken(token)

    fun sendInvite(employeeId: String): InviteSendResult {
        val emp = employees.findById(employeeId)
            ?: return InviteSendResult(
                employeeId = employeeId,
                emailMasked = "***",
                sent = false,
                reason = "not_found",
                channel = "email",
            )
        if (!emp.active) {
            return InviteSendResult(
                employeeId = emp.id,
                emailMasked = EmailMasker.mask(emp.email),
                sent = false,
                reason = "inactive",
                channel = "email",
            )
        }
        if (!mailSender.configured) {
            log.warn("SMTP not configured; invite not sent to {}", EmailMasker.mask(emp.email))
            return InviteSendResult(
                employeeId = emp.id,
                emailMasked = EmailMasker.mask(emp.email),
                sent = false,
                reason = "smtp_not_configured",
                channel = "email",
            )
        }
        val url = inviteUrl(emp.inviteToken)
        mailSender.send(
            MailMessage(
                to = emp.email,
                subject = "App Observer — установка",
                bodyText = buildInviteBody(url),
            ),
        )
        employees.markInviteSent(emp.id)
        return InviteSendResult(
            employeeId = emp.id,
            emailMasked = EmailMasker.mask(emp.email),
            sent = true,
            channel = "email",
        )
    }

    fun sendInvites(employeeIds: List<String>?): InviteBatchResponse {
        val targets = if (employeeIds.isNullOrEmpty()) {
            employees.list(activeOnly = true)
        } else {
            employeeIds.mapNotNull { employees.findById(it) }
        }
        return InviteBatchResponse(results = targets.map { sendInvite(it.id) })
    }

    fun sendMessengerInvite(
        employeeId: String,
        chatIdOverride: String? = null,
        attachApk: Boolean = false,
    ): InviteSendResult {
        val emp = employees.findById(employeeId)
            ?: return InviteSendResult(
                employeeId = employeeId,
                emailMasked = "***",
                sent = false,
                reason = "not_found",
                channel = messengerSender.provider,
            )
        val emailMasked = EmailMasker.mask(emp.email)
        if (!emp.active) {
            return InviteSendResult(
                employeeId = emp.id,
                emailMasked = emailMasked,
                sent = false,
                reason = "inactive",
                channel = messengerSender.provider,
            )
        }
        if (!messengerSender.enabled) {
            log.warn("Messenger distribution disabled; invite not sent to {}", emailMasked)
            return InviteSendResult(
                employeeId = emp.id,
                emailMasked = emailMasked,
                sent = false,
                reason = "messenger_disabled",
                channel = messengerSender.provider,
            )
        }
        if (!messengerSender.configured) {
            log.warn("Messenger not configured; invite not sent to {}", emailMasked)
            return InviteSendResult(
                employeeId = emp.id,
                emailMasked = emailMasked,
                sent = false,
                reason = "messenger_not_configured",
                channel = messengerSender.provider,
            )
        }
        val chatId = chatIdOverride?.trim()?.takeIf { it.isNotEmpty() }
            ?: emp.messengerChatId?.trim()?.takeIf { it.isNotEmpty() }
        if (chatId.isNullOrBlank()) {
            return InviteSendResult(
                employeeId = emp.id,
                emailMasked = emailMasked,
                sent = false,
                reason = "messenger_chat_missing",
                channel = messengerSender.provider,
            )
        }

        val url = inviteUrl(emp.inviteToken)
        val text = buildMessengerInviteBody(url)
        var apkAttached = false
        val document = if (attachApk) {
            buildApkDocumentOrNull()?.also { apkAttached = true }
        } else {
            null
        }

        messengerSender.send(
            MessengerMessage(
                chatId = chatId,
                text = text,
                document = document,
            ),
        )
        employees.markInviteSent(emp.id)
        return InviteSendResult(
            employeeId = emp.id,
            emailMasked = emailMasked,
            sent = true,
            channel = messengerSender.provider,
            messengerChatIdMasked = ChatIdMasker.mask(chatId),
            apkAttached = apkAttached,
        )
    }

    fun sendMessengerInvites(
        employeeIds: List<String>?,
        attachApk: Boolean = false,
    ): InviteBatchResponse {
        val targets = if (employeeIds.isNullOrEmpty()) {
            employees.list(activeOnly = true)
        } else {
            employeeIds.mapNotNull { employees.findById(it) }
        }
        return InviteBatchResponse(
            results = targets.map { sendMessengerInvite(it.id, attachApk = attachApk) },
        )
    }

    fun inviteUrl(token: String): String {
        val base = publicBaseUrl.trimEnd('/')
        return if (base.isBlank()) "/d/$token" else "$base/d/$token"
    }

    fun downloadPageHtml(token: String): String {
        val emp = employees.findByToken(token) ?: throw NoSuchElementException("invite not found")
        val latest = versions.findLatest()
        val apkPath = "/d/$token/apk"
        val absoluteApk = if (publicBaseUrl.isBlank()) apkPath else publicBaseUrl.trimEnd('/') + apkPath
        val qr = QrSvg.encode(absoluteApk)
        val versionLabel = latest?.let { "${it.versionName} (${it.versionCode})" } ?: "пока нет релиза"
        val sizeMb = latest?.let { String.format("%.1f", it.sizeBytes / (1024.0 * 1024.0)) }
        return """
            <!DOCTYPE html>
            <html lang="ru">
            <head>
              <meta charset="utf-8"/>
              <meta name="viewport" content="width=device-width, initial-scale=1"/>
              <title>Установка</title>
              <style>
                body{font-family:system-ui,sans-serif;max-width:28rem;margin:2rem auto;padding:0 1rem;color:#222}
                a.btn{display:inline-block;background:#1a1a1a;color:#fff;padding:.75rem 1.25rem;border-radius:8px;text-decoration:none}
                .qr{margin:1.5rem 0;max-width:12rem}
                .muted{color:#666;font-size:.9rem}
              </style>
            </head>
            <body>
              <h1>Установка приложения</h1>
              <p class="muted">Персональная ссылка. Версия: $versionLabel${sizeMb?.let { ", ~$it МБ" } ?: ""}</p>
              ${if (latest != null) """<p><a class="btn" href="$apkPath">Скачать APK</a></p>""" else "<p>Релиз ещё не опубликован.</p>"}
              <div class="qr">$qr</div>
              <p class="muted">Отсканируйте QR на телефоне или откройте ссылку. Инструкция: <a href="/docs/apk-install">установка из неизвестных источников</a>.</p>
              <p class="muted">Получатель: ${EmailMasker.mask(emp.email)}</p>
            </body>
            </html>
        """.trimIndent()
    }

    private fun buildInviteBody(url: String): String =
        """
        Здравствуйте.

        Вам доступна установка App Observer (служебное приложение наблюдения).

        Ссылка для скачивания:
        $url

        Перед установкой разрешите установку из неизвестных источников для браузера
        (или файлового менеджера). Краткая инструкция:
        ${publicBaseUrl.trimEnd('/')}/docs/apk-install

        Если письмо пришло по ошибке — проигнорируйте его.
        """.trimIndent()

    private fun buildMessengerInviteBody(url: String): String {
        val docs = publicBaseUrl.trimEnd('/').let { base ->
            if (base.isBlank()) "/docs/apk-install" else "$base/docs/apk-install"
        }
        return """
            Установка App Observer (служебное приложение наблюдения).

            Ссылка: $url

            Перед установкой разрешите неизвестные источники. Инструкция: $docs
        """.trimIndent()
    }

    private fun buildApkDocumentOrNull(): MessengerDocument? {
        val latest = versions.findLatest() ?: return null
        if (latest.sizeBytes > TelegramMessengerSender.MAX_DOCUMENT_BYTES) {
            log.warn(
                "Latest APK {} bytes exceeds messenger document limit; sending link only",
                latest.sizeBytes,
            )
            return null
        }
        val bytes = storage.open(latest.storageKey).use { it.readBytes() }
        if (bytes.size > TelegramMessengerSender.MAX_DOCUMENT_BYTES) {
            log.warn("APK bytes exceed messenger limit after read; sending link only")
            return null
        }
        return MessengerDocument(
            fileName = latest.fileName,
            bytes = bytes,
        )
    }

    private fun ApkVersionRecord.toDto() = ApkVersionDto(
        id = id,
        versionCode = versionCode,
        versionName = versionName,
        sha256 = sha256,
        fileName = fileName,
        sizeBytes = sizeBytes,
        releaseNotes = releaseNotes,
        publishedAtMs = publishedAtMs,
        isLatest = isLatest,
    )

    private fun EmployeeRecord.toDto() = EmployeeDto(
        id = id,
        emailMasked = EmailMasker.mask(email),
        invitePath = "/d/$inviteToken",
        createdAtMs = createdAtMs,
        lastInviteSentAtMs = lastInviteSentAtMs,
        active = active,
        messengerChatIdMasked = messengerChatId?.let { ChatIdMasker.mask(it) },
    )

    companion object {
        fun publicBaseUrlFromEnv(): String =
            System.getenv("PUBLIC_BASE_URL")
                ?.trim()
                ?.trimEnd('/')
                .orEmpty()
                .ifBlank {
                    val domain = System.getenv("APP_DOMAIN")?.trim().orEmpty()
                    if (domain.isNotBlank()) "https://$domain" else ""
                }
    }
}

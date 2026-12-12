package ru.gauttama.appobserver.server.distribution

import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.PartData
import io.ktor.http.content.forEachPart
import io.ktor.http.content.streamProvider
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.call
import io.ktor.server.request.receive
import io.ktor.server.request.receiveMultipart
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondOutputStream
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import io.ktor.server.routing.route
import io.ktor.util.AttributeKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.gauttama.appobserver.server.routes.requireAdmin
import java.nio.file.Files

val DistributionServiceKey = AttributeKey<DistributionService>("DistributionService")

fun Route.distributionPublicRoutes() {
    get("/updates/check") {
        val service = call.distribution()
        val current = call.request.queryParameters["versionCode"]?.toIntOrNull()
            ?: throw IllegalArgumentException("versionCode required")
        call.respond(service.checkUpdate(current))
    }

    get("/apk/latest") {
        val service = call.distribution()
        val latest = service.findLatestRecord() ?: throw NoSuchElementException("no apk published")
        call.respondApk(latest, service)
    }

    get("/apk/{versionCode}") {
        val service = call.distribution()
        val code = call.parameters["versionCode"]?.toIntOrNull()
            ?: throw IllegalArgumentException("versionCode required")
        val version = service.findVersionByCode(code) ?: throw NoSuchElementException("apk not found")
        call.respondApk(version, service)
    }

    get("/d/{token}") {
        val service = call.distribution()
        val token = call.parameters["token"].orEmpty()
        call.respondText(service.downloadPageHtml(token), ContentType.Text.Html)
    }

    get("/d/{token}/apk") {
        val service = call.distribution()
        val token = call.parameters["token"].orEmpty()
        service.findActiveByInviteToken(token) ?: throw NoSuchElementException("invite not found")
        val latest = service.findLatestRecord() ?: throw NoSuchElementException("no apk published")
        call.respondApk(latest, service)
    }

    get("/docs/apk-install") {
        val doc = resolveInstallDoc()
        call.respondText(doc, ContentType.Text.Html)
    }
}

fun Route.distributionAdminRoutes() {
    route("/admin/distribution") {
        get("/versions") {
            call.requireAdmin()
            call.respond(call.distribution().listVersions())
        }

        post("/versions") {
            call.requireAdmin()
            val service = call.distribution()
            val multipart = call.receiveMultipart()
            var meta: PublishApkMeta? = null
            var bytes: ByteArray? = null
            multipart.forEachPart { part ->
                when (part) {
                    is PartData.FormItem -> {
                        when (part.name) {
                            "versionCode" -> {
                                val code = part.value.toIntOrNull()
                                    ?: throw IllegalArgumentException("versionCode invalid")
                                meta = (meta ?: PublishApkMeta(versionCode = code, versionName = "0.0.0"))
                                    .copy(versionCode = code)
                            }
                            "versionName" -> {
                                meta = (meta ?: PublishApkMeta(versionCode = 0, versionName = part.value))
                                    .copy(versionName = part.value)
                            }
                            "releaseNotes" -> {
                                meta = (meta ?: PublishApkMeta(versionCode = 0, versionName = "0.0.0"))
                                    .copy(releaseNotes = part.value)
                            }
                            "fileName" -> {
                                meta = (meta ?: PublishApkMeta(versionCode = 0, versionName = "0.0.0"))
                                    .copy(fileName = part.value)
                            }
                            "meta" -> {
                                // optional JSON blob in form field
                            }
                        }
                    }
                    is PartData.FileItem -> {
                        bytes = withContext(Dispatchers.IO) { part.streamProvider().readBytes() }
                        if (meta?.fileName.isNullOrBlank() && !part.originalFileName.isNullOrBlank()) {
                            meta = (meta ?: PublishApkMeta(versionCode = 0, versionName = "0.0.0"))
                                .copy(fileName = part.originalFileName!!)
                        }
                    }
                    else -> Unit
                }
                part.dispose()
            }
            val publishMeta = meta ?: throw IllegalArgumentException("version metadata required")
            val apkBytes = bytes ?: throw IllegalArgumentException("apk file required")
            val published = service.publishApk(publishMeta, apkBytes)
            call.respond(HttpStatusCode.Created, published)
        }

        get("/employees") {
            call.requireAdmin()
            call.respond(call.distribution().listEmployees())
        }

        post("/employees") {
            call.requireAdmin()
            val body = call.receive<CreateEmployeeRequest>()
            val created = call.distribution().addEmployee(
                email = body.email,
                messengerChatId = body.messengerChatId,
            )
            call.respond(HttpStatusCode.Created, created)
        }

        delete("/employees/{id}") {
            call.requireAdmin()
            val id = call.parameters["id"].orEmpty()
            val ok = call.distribution().deactivateEmployee(id)
            if (!ok) throw NoSuchElementException("employee not found")
            call.respond(HttpStatusCode.NoContent)
        }

        put("/employees/{id}/messenger-chat") {
            call.requireAdmin()
            val id = call.parameters["id"].orEmpty()
            val body = call.receive<SetMessengerChatRequest>()
            val updated = call.distribution().setMessengerChatId(id, body.chatId)
                ?: throw NoSuchElementException("employee not found")
            call.respond(updated)
        }

        post("/employees/{id}/invite") {
            call.requireAdmin()
            val id = call.parameters["id"].orEmpty()
            val result = call.distribution().sendInvite(id)
            val status = when {
                result.sent -> HttpStatusCode.OK
                result.reason == "not_found" -> HttpStatusCode.NotFound
                result.reason == "smtp_not_configured" -> HttpStatusCode.ServiceUnavailable
                else -> HttpStatusCode.BadRequest
            }
            call.respond(status, result)
        }

        post("/employees/{id}/messenger") {
            call.requireAdmin()
            val id = call.parameters["id"].orEmpty()
            val body = runCatching { call.receive<MessengerInviteRequest>() }
                .getOrDefault(MessengerInviteRequest())
            val result = call.distribution().sendMessengerInvite(
                employeeId = id,
                chatIdOverride = body.chatId,
                attachApk = body.attachApk,
            )
            call.respond(messengerHttpStatus(result), result)
        }

        post("/invites/send") {
            call.requireAdmin()
            val body = runCatching { call.receive<InviteBatchRequest>() }
                .getOrDefault(InviteBatchRequest())
            call.respond(call.distribution().sendInvites(body.employeeIds))
        }

        post("/messenger/send") {
            call.requireAdmin()
            val body = runCatching { call.receive<MessengerBatchRequest>() }
                .getOrDefault(MessengerBatchRequest())
            call.respond(
                call.distribution().sendMessengerInvites(
                    employeeIds = body.employeeIds,
                    attachApk = body.attachApk,
                ),
            )
        }
    }
}

private fun messengerHttpStatus(result: InviteSendResult): HttpStatusCode = when {
    result.sent -> HttpStatusCode.OK
    result.reason == "not_found" -> HttpStatusCode.NotFound
    result.reason == "messenger_disabled" ||
        result.reason == "messenger_not_configured" -> HttpStatusCode.ServiceUnavailable
    else -> HttpStatusCode.BadRequest
}

private fun ApplicationCall.distribution(): DistributionService =
    application.attributes[DistributionServiceKey]

private suspend fun ApplicationCall.respondApk(version: ApkVersionRecord, service: DistributionService) {
    response.header(HttpHeaders.ContentDisposition, "attachment; filename=\"${version.fileName}\"")
    response.header("X-APK-Version-Code", version.versionCode.toString())
    response.header("X-APK-SHA256", version.sha256)
    respondOutputStream(ContentType.Application.OctetStream) {
        withContext(Dispatchers.IO) {
            service.openApkStream(version).use { input -> input.copyTo(this@respondOutputStream) }
        }
    }
}

private fun resolveInstallDoc(): String {
    val candidates = listOf(
        "docs/apk-install.md",
        "../docs/apk-install.md",
    )
    val md = candidates.firstOrNull { Files.exists(java.nio.file.Path.of(it)) }
        ?.let { Files.readString(java.nio.file.Path.of(it)) }
        ?: DEFAULT_INSTALL_HINT
    return """
        <!DOCTYPE html>
        <html lang="ru"><head><meta charset="utf-8"/><meta name="viewport" content="width=device-width, initial-scale=1"/>
        <title>Установка APK</title>
        <style>body{font-family:system-ui,sans-serif;max-width:40rem;margin:2rem auto;padding:0 1rem;line-height:1.45}
        pre,code{white-space:pre-wrap}</style></head>
        <body><pre>${md.replace("<", "&lt;")}</pre></body></html>
    """.trimIndent()
}

private const val DEFAULT_INSTALL_HINT =
    "Разрешите установку из неизвестных источников для браузера, затем откройте скачанный APK."

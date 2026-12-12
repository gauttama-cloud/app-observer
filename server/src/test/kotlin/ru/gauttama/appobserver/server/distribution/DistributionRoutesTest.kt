package ru.gauttama.appobserver.server.distribution

import io.ktor.client.request.delete
import io.ktor.client.request.forms.formData
import io.ktor.client.request.forms.submitFormWithBinaryData
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.client.statement.readBytes
import io.ktor.http.ContentType
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.config.MapApplicationConfig
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import ru.gauttama.appobserver.server.distribution.mail.RecordingMailSender
import ru.gauttama.appobserver.server.distribution.storage.FileApkStorage
import ru.gauttama.appobserver.server.module
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DistributionRoutesTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `publish apk update check download page invite email mocked`() = testApplication {
        environment { config = MapApplicationConfig() }
        val storage = FileApkStorage(Files.createTempDirectory("apk-dist-test"))
        val mail = RecordingMailSender()
        application {
            module(
                testing = true,
                apkStorage = storage,
                mailSender = mail,
                publicBaseUrl = "http://localhost:8080",
            )
        }

        val apkBytes = "PK-fake-apk-content-for-test".toByteArray()
        val publish = client.submitFormWithBinaryData(
            url = "/admin/distribution/versions",
            formData = formData {
                append("versionCode", "42")
                append("versionName", "0.2.0")
                append("releaseNotes", "AO-3")
                append(
                    "file",
                    apkBytes,
                    Headers.build {
                        append(HttpHeaders.ContentType, "application/vnd.android.package-archive")
                        append(HttpHeaders.ContentDisposition, "filename=\"app-observer-release.apk\"")
                    },
                )
            },
        )
        assertEquals(HttpStatusCode.Created, publish.status)
        assertTrue(publish.bodyAsText().contains("\"versionCode\": 42") || publish.bodyAsText().contains("\"versionCode\":42"))

        val noUpdate = client.get("/updates/check?versionCode=42")
        assertEquals(HttpStatusCode.OK, noUpdate.status)
        assertTrue(noUpdate.bodyAsText().contains("\"updateAvailable\": false") || noUpdate.bodyAsText().contains("\"updateAvailable\":false"))

        val yesUpdate = client.get("/updates/check?versionCode=1")
        assertEquals(HttpStatusCode.OK, yesUpdate.status)
        val yesBody = yesUpdate.bodyAsText()
        assertTrue(yesBody.contains("\"updateAvailable\": true") || yesBody.contains("\"updateAvailable\":true"))
        assertTrue(yesBody.contains("/apk/latest"))

        val latest = client.get("/apk/latest")
        assertEquals(HttpStatusCode.OK, latest.status)
        assertEquals(apkBytes.toList(), latest.readBytes().toList())

        val createEmp = client.post("/admin/distribution/employees") {
            contentType(ContentType.Application.Json)
            setBody("""{"email":"Alice.Tester@Example.COM"}""")
        }
        assertEquals(HttpStatusCode.Created, createEmp.status)
        val createdText = createEmp.bodyAsText()
        assertTrue(createdText.contains("a***@example.com"))
        assertFalse(createdText.contains("Alice.Tester@Example.COM", ignoreCase = false))
        assertTrue(createdText.contains("/d/"))

        val created = json.parseToJsonElement(createdText).jsonObject
        val employee = created["employee"]!!.jsonObject
        val employeeId = employee["id"]!!.jsonPrimitive.content
        val invitePath = employee["invitePath"]!!.jsonPrimitive.content

        val list = client.get("/admin/distribution/employees")
        assertEquals(HttpStatusCode.OK, list.status)
        val listBody = list.bodyAsText()
        assertTrue(listBody.contains("a***@example.com"))
        assertFalse(listBody.contains("alice.tester@example.com"))

        val invite = client.post("/admin/distribution/employees/$employeeId/invite")
        assertEquals(HttpStatusCode.OK, invite.status)
        assertEquals(1, mail.sent.size)
        assertEquals("alice.tester@example.com", mail.sent.single().to)
        assertTrue(mail.sent.single().bodyText.contains(invitePath))

        val page = client.get(invitePath)
        assertEquals(HttpStatusCode.OK, page.status)
        val html = page.bodyAsText()
        assertTrue(html.contains("Скачать APK"))
        assertTrue(html.contains("<svg"))
        assertTrue(html.contains("a***@example.com"))
        assertFalse(html.contains("alice.tester@example.com"))

        val personalApk = client.get("$invitePath/apk")
        assertEquals(HttpStatusCode.OK, personalApk.status)
        assertEquals(apkBytes.toList(), personalApk.readBytes().toList())

        val deactivate = client.delete("/admin/distribution/employees/$employeeId")
        assertEquals(HttpStatusCode.NoContent, deactivate.status)
        val gone = client.get(invitePath)
        assertEquals(HttpStatusCode.NotFound, gone.status)
    }

    @Test
    fun `invite without smtp returns 503 and does not leak email`() = testApplication {
        environment { config = MapApplicationConfig() }
        val storage = FileApkStorage(Files.createTempDirectory("apk-dist-nosmtp"))
        application {
            module(
                testing = true,
                apkStorage = storage,
                mailSender = ru.gauttama.appobserver.server.distribution.mail.NoopMailSender(),
                publicBaseUrl = "http://localhost:8080",
            )
        }
        val create = client.post("/admin/distribution/employees") {
            contentType(ContentType.Application.Json)
            setBody("""{"email":"bob@corp.test"}""")
        }
        val id = json.parseToJsonElement(create.bodyAsText()).jsonObject["employee"]!!.jsonObject["id"]!!.jsonPrimitive.content
        val invite = client.post("/admin/distribution/employees/$id/invite")
        assertEquals(HttpStatusCode.ServiceUnavailable, invite.status)
        assertTrue(invite.bodyAsText().contains("b***@corp.test"))
        assertFalse(invite.bodyAsText().contains("bob@corp.test"))
    }

    @Test
    fun `batch invite uses mock mailer`() = testApplication {
        environment { config = MapApplicationConfig() }
        val mail = RecordingMailSender()
        application {
            module(
                testing = true,
                apkStorage = FileApkStorage(Files.createTempDirectory("apk-batch")),
                mailSender = mail,
                publicBaseUrl = "https://observer.example",
            )
        }
        client.post("/admin/distribution/employees") {
            contentType(ContentType.Application.Json)
            setBody("""{"email":"one@ex.test"}""")
        }
        client.post("/admin/distribution/employees") {
            contentType(ContentType.Application.Json)
            setBody("""{"email":"two@ex.test"}""")
        }
        val batch = client.post("/admin/distribution/invites/send") {
            contentType(ContentType.Application.Json)
            setBody("{}")
        }
        assertEquals(HttpStatusCode.OK, batch.status)
        assertEquals(2, mail.sent.size)
        val body = json.parseToJsonElement(batch.bodyAsText()).jsonObject
        assertEquals(2, body["results"]!!.jsonArray.size)
    }
}

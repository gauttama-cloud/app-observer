package ru.gauttama.appobserver.server.distribution.messenger

import io.ktor.client.request.forms.formData
import io.ktor.client.request.forms.submitFormWithBinaryData
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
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
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class MessengerDistributionRoutesTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `messenger invite sends link and optional apk via mock sender`() = testApplication {
        environment { config = MapApplicationConfig() }
        val storage = FileApkStorage(Files.createTempDirectory("apk-msg"))
        val messenger = RecordingMessengerSender()
        application {
            module(
                testing = true,
                apkStorage = storage,
                mailSender = RecordingMailSender(),
                messengerSender = messenger,
                publicBaseUrl = "https://observer.example",
            )
        }

        val apkBytes = "PK-messenger-apk".toByteArray()
        client.submitFormWithBinaryData(
            url = "/admin/distribution/versions",
            formData = formData {
                append("versionCode", "7")
                append("versionName", "0.7.0")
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

        val create = client.post("/admin/distribution/employees") {
            contentType(ContentType.Application.Json)
            setBody("""{"email":"dev@example.com","messengerChatId":"123456789"}""")
        }
        assertEquals(HttpStatusCode.Created, create.status)
        val createBody = create.bodyAsText()
        assertTrue(createBody.contains("***6789"))
        assertFalse(createBody.contains("123456789"))
        val employeeId = json.parseToJsonElement(createBody)
            .jsonObject["employee"]!!.jsonObject["id"]!!.jsonPrimitive.content

        val send = client.post("/admin/distribution/employees/$employeeId/messenger") {
            contentType(ContentType.Application.Json)
            setBody("""{"attachApk":true}""")
        }
        assertEquals(HttpStatusCode.OK, send.status)
        val sendBody = send.bodyAsText()
        assertTrue(sendBody.contains("\"sent\": true") || sendBody.contains("\"sent\":true"))
        assertTrue(sendBody.contains("telegram"))
        assertTrue(sendBody.contains("***6789"))
        assertFalse(sendBody.contains("123456789"))
        assertTrue(sendBody.contains("\"apkAttached\": true") || sendBody.contains("\"apkAttached\":true"))

        assertEquals(1, messenger.sent.size)
        val message = messenger.sent.single()
        assertEquals("123456789", message.chatId)
        assertTrue(message.text.contains("https://observer.example/d/"))
        assertNotNull(message.document)
        assertEquals(apkBytes.toList(), message.document!!.bytes.toList())
    }

    @Test
    fun `messenger disabled returns 503`() = testApplication {
        environment { config = MapApplicationConfig() }
        application {
            module(
                testing = true,
                apkStorage = FileApkStorage(Files.createTempDirectory("apk-msg-off")),
                messengerSender = DisabledMessengerSender(),
                publicBaseUrl = "http://localhost:8080",
            )
        }
        val create = client.post("/admin/distribution/employees") {
            contentType(ContentType.Application.Json)
            setBody("""{"email":"a@b.test","messengerChatId":"42"}""")
        }
        val id = json.parseToJsonElement(create.bodyAsText())
            .jsonObject["employee"]!!.jsonObject["id"]!!.jsonPrimitive.content
        val send = client.post("/admin/distribution/employees/$id/messenger")
        assertEquals(HttpStatusCode.ServiceUnavailable, send.status)
        assertTrue(send.bodyAsText().contains("messenger_disabled"))
    }

    @Test
    fun `messenger not configured returns 503`() = testApplication {
        environment { config = MapApplicationConfig() }
        application {
            module(
                testing = true,
                apkStorage = FileApkStorage(Files.createTempDirectory("apk-msg-noop")),
                messengerSender = NoopMessengerSender(),
                publicBaseUrl = "http://localhost:8080",
            )
        }
        val create = client.post("/admin/distribution/employees") {
            contentType(ContentType.Application.Json)
            setBody("""{"email":"c@d.test","messengerChatId":"99"}""")
        }
        val id = json.parseToJsonElement(create.bodyAsText())
            .jsonObject["employee"]!!.jsonObject["id"]!!.jsonPrimitive.content
        val send = client.post("/admin/distribution/employees/$id/messenger")
        assertEquals(HttpStatusCode.ServiceUnavailable, send.status)
        assertTrue(send.bodyAsText().contains("messenger_not_configured"))
    }

    @Test
    fun `missing chat id returns 400 and put binds chat`() = testApplication {
        environment { config = MapApplicationConfig() }
        val messenger = RecordingMessengerSender()
        application {
            module(
                testing = true,
                apkStorage = FileApkStorage(Files.createTempDirectory("apk-msg-chat")),
                messengerSender = messenger,
                publicBaseUrl = "http://localhost:8080",
            )
        }
        val create = client.post("/admin/distribution/employees") {
            contentType(ContentType.Application.Json)
            setBody("""{"email":"nochat@ex.test"}""")
        }
        val id = json.parseToJsonElement(create.bodyAsText())
            .jsonObject["employee"]!!.jsonObject["id"]!!.jsonPrimitive.content

        val missing = client.post("/admin/distribution/employees/$id/messenger")
        assertEquals(HttpStatusCode.BadRequest, missing.status)
        assertTrue(missing.bodyAsText().contains("messenger_chat_missing"))

        val bind = client.put("/admin/distribution/employees/$id/messenger-chat") {
            contentType(ContentType.Application.Json)
            setBody("""{"chatId":"555667788"}""")
        }
        assertEquals(HttpStatusCode.OK, bind.status)
        assertTrue(bind.bodyAsText().contains("***7788"))
        assertFalse(bind.bodyAsText().contains("555667788"))

        val send = client.post("/admin/distribution/employees/$id/messenger") {
            contentType(ContentType.Application.Json)
            setBody("""{"attachApk":false}""")
        }
        assertEquals(HttpStatusCode.OK, send.status)
        assertEquals("555667788", messenger.sent.single().chatId)
        assertTrue(messenger.sent.single().document == null)
    }

    @Test
    fun `batch messenger send uses stored chats`() = testApplication {
        environment { config = MapApplicationConfig() }
        val messenger = RecordingMessengerSender()
        application {
            module(
                testing = true,
                apkStorage = FileApkStorage(Files.createTempDirectory("apk-msg-batch")),
                messengerSender = messenger,
                publicBaseUrl = "https://obs.test",
            )
        }
        val id1 = json.parseToJsonElement(
            client.post("/admin/distribution/employees") {
                contentType(ContentType.Application.Json)
                setBody("""{"email":"one@ex.test","messengerChatId":"111000111"}""")
            }.bodyAsText(),
        ).jsonObject["employee"]!!.jsonObject["id"]!!.jsonPrimitive.content
        val id2 = json.parseToJsonElement(
            client.post("/admin/distribution/employees") {
                contentType(ContentType.Application.Json)
                setBody("""{"email":"two@ex.test","messengerChatId":"222000222"}""")
            }.bodyAsText(),
        ).jsonObject["employee"]!!.jsonObject["id"]!!.jsonPrimitive.content
        // Явные id — общая H2 между тестами не должна подмешивать чужих сотрудников.
        val batch = client.post("/admin/distribution/messenger/send") {
            contentType(ContentType.Application.Json)
            setBody("""{"employeeIds":["$id1","$id2"],"attachApk":false}""")
        }
        assertEquals(HttpStatusCode.OK, batch.status)
        assertEquals(2, messenger.sent.size)
        val results = json.parseToJsonElement(batch.bodyAsText()).jsonObject["results"]!!.jsonArray
        assertEquals(2, results.size)
        assertTrue(results.all { it.jsonObject["sent"]!!.jsonPrimitive.content == "true" })
    }

    @Test
    fun `chat id override does not require stored chat`() = testApplication {
        environment { config = MapApplicationConfig() }
        val messenger = RecordingMessengerSender()
        application {
            module(
                testing = true,
                apkStorage = FileApkStorage(Files.createTempDirectory("apk-msg-override")),
                messengerSender = messenger,
                publicBaseUrl = "http://localhost:8080",
            )
        }
        val create = client.post("/admin/distribution/employees") {
            contentType(ContentType.Application.Json)
            setBody("""{"email":"tmp@ex.test"}""")
        }
        val id = json.parseToJsonElement(create.bodyAsText())
            .jsonObject["employee"]!!.jsonObject["id"]!!.jsonPrimitive.content
        val send = client.post("/admin/distribution/employees/$id/messenger") {
            contentType(ContentType.Application.Json)
            setBody("""{"chatId":"override-chat-42"}""")
        }
        assertEquals(HttpStatusCode.OK, send.status)
        assertEquals("override-chat-42", messenger.sent.single().chatId)
    }
}

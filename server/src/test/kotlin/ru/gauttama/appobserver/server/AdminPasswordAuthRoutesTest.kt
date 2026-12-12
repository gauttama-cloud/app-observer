package ru.gauttama.appobserver.server

import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.config.MapApplicationConfig
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import ru.gauttama.appobserver.server.security.AdminPasswordAuth
import ru.gauttama.appobserver.server.security.DeviceAuth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AdminPasswordAuthRoutesTest {

    @Test
    fun `login without ADMIN_PASSWORD_HASH is fail-closed 503`() = testApplication {
        environment { config = MapApplicationConfig() }
        application {
            module(
                testing = true,
                deviceAuth = DeviceAuth(setOf("dev"), enforceAllowlist = true),
                startAnalysisWorker = false,
                adminPasswordAuth = AdminPasswordAuth(null),
            )
        }
        val status = client.get("/admin/auth/status")
        assertEquals(HttpStatusCode.ServiceUnavailable, status.status)
        assertTrue(status.bodyAsText().contains("fail-closed") || status.bodyAsText().contains("не задан"))

        val login = client.post("/admin/auth/login") {
            contentType(ContentType.Application.Json)
            setBody("""{"password":"any"}""")
        }
        assertEquals(HttpStatusCode.ServiceUnavailable, login.status)

        val toggles = client.get("/admin/toggles")
        assertEquals(HttpStatusCode.Unauthorized, toggles.status)
    }

    @Test
    fun `login with hash issues session and toggles LWW works`() = testApplication {
        environment { config = MapApplicationConfig() }
        val hash = AdminPasswordAuth.hashPassword("test-only-local-secret")
        application {
            module(
                testing = true,
                deviceAuth = DeviceAuth(setOf("dev"), enforceAllowlist = true),
                startAnalysisWorker = false,
                adminPasswordAuth = AdminPasswordAuth(hash),
            )
        }

        val bad = client.post("/admin/auth/login") {
            contentType(ContentType.Application.Json)
            setBody("""{"password":"wrong"}""")
        }
        assertEquals(HttpStatusCode.Unauthorized, bad.status)

        val ok = client.post("/admin/auth/login") {
            contentType(ContentType.Application.Json)
            setBody("""{"password":"test-only-local-secret"}""")
        }
        assertEquals(HttpStatusCode.OK, ok.status)
        val token = Json.parseToJsonElement(ok.bodyAsText()).jsonObject["token"]!!.jsonPrimitive.content
        assertTrue(token.isNotBlank())

        val get = client.get("/admin/toggles?device=_default") {
            header("X-Admin-Session", token)
        }
        assertEquals(HttpStatusCode.OK, get.status)
        assertTrue(get.bodyAsText().contains("maskingEnabled"))

        val putWeb = client.put("/admin/toggles?device=eva-1") {
            header("X-Admin-Session", token)
            contentType(ContentType.Application.Json)
            setBody(
                """
                {"maskingEnabled":true,"aiAnalysisOptIn":true,"voiceOptIn":false,
                 "voiceFrustrationOptIn":false,"screenCaptureOptIn":false,
                 "updatedAtMs":2000,"source":"web"}
                """.trimIndent(),
            )
        }
        assertEquals(HttpStatusCode.OK, putWeb.status)
        assertTrue(putWeb.bodyAsText().contains("\"aiAnalysisOptIn\": true") ||
            putWeb.bodyAsText().contains("\"aiAnalysisOptIn\":true"))

        // Phone LWW: older timestamp ignored
        val phoneLose = client.put("/config/toggles?device=eva-1") {
            header("X-Device-Token", "dev")
            contentType(ContentType.Application.Json)
            setBody(
                """
                {"aiAnalysisOptIn":false,"updatedAtMs":1000,"source":"phone"}
                """.trimIndent(),
            )
        }
        assertEquals(HttpStatusCode.OK, phoneLose.status)
        assertTrue(phoneLose.bodyAsText().contains("\"aiAnalysisOptIn\": true") ||
            phoneLose.bodyAsText().contains("\"aiAnalysisOptIn\":true"))

        // Phone LWW: newer wins
        val phoneWin = client.put("/config/toggles?device=eva-1") {
            header("X-Device-Token", "dev")
            contentType(ContentType.Application.Json)
            setBody(
                """
                {"aiAnalysisOptIn":false,"updatedAtMs":3000,"source":"phone"}
                """.trimIndent(),
            )
        }
        assertEquals(HttpStatusCode.OK, phoneWin.status)
        assertTrue(phoneWin.bodyAsText().contains("\"aiAnalysisOptIn\": false") ||
            phoneWin.bodyAsText().contains("\"aiAnalysisOptIn\":false"))
    }

    @Test
    fun `AdminPasswordAuth verify rejects blank hash`() {
        val auth = AdminPasswordAuth(null)
        assertFalse(auth.isConfigured())
        assertFalse(auth.verify("x"))
    }
}

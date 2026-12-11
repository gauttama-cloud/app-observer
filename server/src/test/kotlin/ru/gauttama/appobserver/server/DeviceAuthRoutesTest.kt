package ru.gauttama.appobserver.server

import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.config.MapApplicationConfig
import io.ktor.server.testing.testApplication
import ru.gauttama.appobserver.server.security.DeviceAuth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DeviceAuthRoutesTest {

    @Test
    fun `health is public`() = testApplication {
        environment { config = MapApplicationConfig() }
        application {
            module(
                testing = true,
                deviceAuth = DeviceAuth(setOf("good-key"), enforceAllowlist = true),
                startAnalysisWorker = false,
            )
        }
        val response = client.get("/health")
        assertEquals(HttpStatusCode.OK, response.status)
    }

    @Test
    fun `sessions without token returns 401`() = testApplication {
        environment { config = MapApplicationConfig() }
        application {
            module(
                testing = true,
                deviceAuth = DeviceAuth(setOf("good-key"), enforceAllowlist = true),
                startAnalysisWorker = false,
            )
        }
        val response = client.post("/sessions") {
            contentType(ContentType.Application.Json)
            setBody(
                """
                {"id":"s1","targetPackage":"com.example","startedAtMs":1,"status":"ACTIVE"}
                """.trimIndent(),
            )
        }
        assertEquals(HttpStatusCode.Unauthorized, response.status)
    }

    @Test
    fun `sessions with wrong token returns 401`() = testApplication {
        environment { config = MapApplicationConfig() }
        application {
            module(
                testing = true,
                deviceAuth = DeviceAuth(setOf("good-key"), enforceAllowlist = true),
                startAnalysisWorker = false,
            )
        }
        val response = client.post("/sessions") {
            header("X-Device-Token", "bad-key")
            contentType(ContentType.Application.Json)
            setBody(
                """
                {"id":"s1","targetPackage":"com.example","startedAtMs":1,"status":"ACTIVE"}
                """.trimIndent(),
            )
        }
        assertEquals(HttpStatusCode.Unauthorized, response.status)
    }

    @Test
    fun `sessions with valid token succeeds`() = testApplication {
        environment { config = MapApplicationConfig() }
        application {
            module(
                testing = true,
                deviceAuth = DeviceAuth(setOf("good-key"), enforceAllowlist = true),
                startAnalysisWorker = false,
            )
        }
        val response = client.post("/sessions") {
            header("X-Device-Token", "good-key")
            contentType(ContentType.Application.Json)
            setBody(
                """
                {"id":"s-auth","targetPackage":"com.example","startedAtMs":1,"status":"ACTIVE"}
                """.trimIndent(),
            )
        }
        assertEquals(HttpStatusCode.Created, response.status)
        assertTrue(response.status.value in 200..299)
    }
}

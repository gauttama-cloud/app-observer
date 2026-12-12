package ru.gauttama.appobserver.server

import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.config.MapApplicationConfig
import io.ktor.server.testing.testApplication
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TestRunRoutesTest {

    @Test
    fun `create list get test-run idempotent and rejects unmasked`() = testApplication {
        environment {
            config = MapApplicationConfig()
        }
        application {
            module(testing = true)
        }

        val body =
            """
            {
              "runId": "run-ao15-1",
              "scenarioId": "smoke-launch-nav",
              "scenarioName": "Smoke",
              "targetPackage": "my.android.calc",
              "observerSessionId": "sess-1",
              "startedAtMs": 1700000000000,
              "endedAtMs": 1700000000500,
              "status": "PASSED",
              "observerEventCount": 3,
              "payloadsMasked": true,
              "deviceHint": "eva",
              "reportJson": "{\"runId\":\"run-ao15-1\",\"status\":\"PASSED\"}"
            }
            """.trimIndent()

        val created = client.post("/test-runs") {
            header("X-Device-Token", "dev-token-abc")
            contentType(ContentType.Application.Json)
            setBody(body)
        }
        assertEquals(HttpStatusCode.Created, created.status)

        val dup = client.post("/test-runs") {
            header("X-Device-Token", "dev-token-abc")
            contentType(ContentType.Application.Json)
            setBody(body)
        }
        assertEquals(HttpStatusCode.OK, dup.status)
        assertTrue(dup.bodyAsText().contains("duplicate"))

        val list = client.get("/test-runs") {
            header("X-Device-Token", "dev-token-abc")
        }
        assertEquals(HttpStatusCode.OK, list.status)
        assertTrue(list.bodyAsText().contains("run-ao15-1"))

        val detail = client.get("/test-runs/run-ao15-1") {
            header("X-Device-Token", "dev-token-abc")
        }
        assertEquals(HttpStatusCode.OK, detail.status)
        assertTrue(detail.bodyAsText().contains("payloadsMasked"))

        val rejected = client.post("/test-runs") {
            header("X-Device-Token", "dev-token-abc")
            contentType(ContentType.Application.Json)
            setBody(
                """
                {
                  "runId": "run-bad",
                  "scenarioId": "x",
                  "scenarioName": "x",
                  "targetPackage": "a.b",
                  "startedAtMs": 1,
                  "endedAtMs": 2,
                  "status": "PASSED",
                  "payloadsMasked": false,
                  "reportJson": "{}"
                }
                """.trimIndent(),
            )
        }
        assertEquals(HttpStatusCode.BadRequest, rejected.status)
    }
}

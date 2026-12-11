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

class SessionRoutesTest {

    @Test
    fun `create session list append events idempotent`() = testApplication {
        environment {
            config = MapApplicationConfig()
        }
        application {
            module(testing = true)
        }

        val createResponse = client.post("/sessions") {
            header("X-Device-Token", "dev-token-abc")
            contentType(ContentType.Application.Json)
            setBody(
                """
                {
                  "id": "sess-1",
                  "targetPackage": "com.example.target",
                  "startedAtMs": 1700000000000,
                  "status": "ACTIVE"
                }
                """.trimIndent(),
            )
        }
        assertEquals(HttpStatusCode.Created, createResponse.status)

        val batchBody =
            """
            {
              "batchId": "batch-1",
              "events": [
                {
                  "id": "evt-1",
                  "sessionId": "sess-1",
                  "timestampMs": 1700000000100,
                  "elapsedRealtimeNanos": 123456789,
                  "seq": 1,
                  "operatorActionId": null,
                  "source": "TARGET_APP",
                  "type": "view_clicked",
                  "payloadJson": "{\"text\":\"ok\"}"
                }
              ]
            }
            """.trimIndent()

        val first = client.post("/sessions/sess-1/events") {
            header("X-Device-Token", "dev-token-abc")
            header("Idempotency-Key", "batch-1")
            contentType(ContentType.Application.Json)
            setBody(batchBody)
        }
        assertEquals(HttpStatusCode.Accepted, first.status)

        val second = client.post("/sessions/sess-1/events") {
            header("X-Device-Token", "dev-token-abc")
            header("Idempotency-Key", "batch-1")
            contentType(ContentType.Application.Json)
            setBody(batchBody)
        }
        assertEquals(HttpStatusCode.OK, second.status)
        assertTrue(second.bodyAsText().contains("duplicate"))

        val detail = client.get("/sessions/sess-1") {
            header("X-Device-Token", "dev-token-abc")
        }
        assertEquals(HttpStatusCode.OK, detail.status)
        val detailBody = detail.bodyAsText()
        assertTrue(detailBody.contains("elapsedRealtimeNanos"))
        assertTrue(detailBody.contains("123456789"))
        assertTrue(detailBody.contains("\"seq\":1") || detailBody.contains("\"seq\": 1"))

        val listResponse = client.get("/sessions") {
            header("X-Device-Token", "dev-token-abc")
        }
        assertEquals(HttpStatusCode.OK, listResponse.status)
        assertTrue(listResponse.bodyAsText().contains("sess-1"))

        val configResponse = client.get("/config") {
            header("X-Device-Token", "dev-token-abc")
        }
        assertEquals(HttpStatusCode.OK, configResponse.status)
        assertTrue(configResponse.bodyAsText().contains("suggestedPackages"))
    }
}

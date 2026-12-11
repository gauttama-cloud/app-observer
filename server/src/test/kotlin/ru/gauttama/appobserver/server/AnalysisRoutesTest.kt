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
import ru.gauttama.appobserver.server.ai.AiAnalysisToggle
import ru.gauttama.appobserver.server.ai.MockLlmProvider
import ru.gauttama.appobserver.server.ai.TokenBudget
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AnalysisRoutesTest {

    @Test
    fun `opt-in false never calls llm and stores DISABLED`() = testApplication {
        environment { config = MapApplicationConfig() }
        val mock = MockLlmProvider()
        val toggle = AiAnalysisToggle(initialEnabled = true)
        application {
            module(
                testing = true,
                llmProvider = mock,
                aiToggle = toggle,
                startAnalysisWorker = false,
            )
        }

        client.post("/sessions") {
            header("X-Device-Token", "dev-ai")
            contentType(ContentType.Application.Json)
            setBody(
                """
                {
                  "id": "sess-no-ai",
                  "targetPackage": "com.example.target",
                  "startedAtMs": 1700000000000,
                  "status": "ACTIVE",
                  "aiAnalysisOptIn": false
                }
                """.trimIndent(),
            )
        }.also { assertEquals(HttpStatusCode.Created, it.status) }

        client.post("/sessions/sess-no-ai/events") {
            header("X-Device-Token", "dev-ai")
            header("Idempotency-Key", "b-no-ai")
            contentType(ContentType.Application.Json)
            setBody(
                """
                {
                  "batchId": "b-no-ai",
                  "events": [
                    {
                      "id": "e1",
                      "sessionId": "sess-no-ai",
                      "timestampMs": 1700000000100,
                      "source": "TARGET_APP",
                      "type": "view_clicked",
                      "payloadJson": "{\"text\":\"ok\"}"
                    }
                  ]
                }
                """.trimIndent(),
            )
        }

        val analysis = client.get("/analysis/sessions/sess-no-ai") {
            header("X-Device-Token", "dev-ai")
        }
        assertEquals(HttpStatusCode.OK, analysis.status)
        assertTrue(analysis.bodyAsText().contains("DISABLED"))
        assertEquals(0, mock.callCount)
    }

    @Test
    fun `global toggle off blocks llm and admin can enable`() = testApplication {
        environment { config = MapApplicationConfig() }
        val mock = MockLlmProvider()
        val toggle = AiAnalysisToggle(initialEnabled = false)
        application {
            module(
                testing = true,
                llmProvider = mock,
                aiToggle = toggle,
                tokenBudget = TokenBudget(dailyTokenBudget = 1_000_000, dailyRequestBudget = 1000),
                startAnalysisWorker = false,
            )
        }

        client.post("/sessions") {
            header("X-Device-Token", "dev-ai2")
            contentType(ContentType.Application.Json)
            setBody(
                """
                {
                  "id": "sess-ai",
                  "targetPackage": "com.example.target",
                  "startedAtMs": 1700000000000,
                  "status": "STOPPED",
                  "endedAtMs": 1700000060000,
                  "aiAnalysisOptIn": true
                }
                """.trimIndent(),
            )
        }

        client.post("/sessions/sess-ai/events") {
            header("X-Device-Token", "dev-ai2")
            header("Idempotency-Key", "b-ai")
            contentType(ContentType.Application.Json)
            setBody(
                """
                {
                  "batchId": "b-ai",
                  "events": [
                    {
                      "id": "e-crash",
                      "sessionId": "sess-ai",
                      "timestampMs": 1700000001000,
                      "source": "SYSTEM",
                      "type": "app_crash",
                      "payloadJson": "{}"
                    },
                    {
                      "id": "e-click1",
                      "sessionId": "sess-ai",
                      "timestampMs": 1700000002000,
                      "source": "TARGET_APP",
                      "type": "view_clicked",
                      "payloadJson": "{\"className\":\"Login\"}"
                    },
                    {
                      "id": "e-win",
                      "sessionId": "sess-ai",
                      "timestampMs": 1700000002500,
                      "source": "TARGET_APP",
                      "type": "window_state_changed",
                      "payloadJson": "{\"className\":\"HomeActivity\"}"
                    }
                  ]
                }
                """.trimIndent(),
            )
        }

        val disabled = client.get("/analysis/sessions/sess-ai") {
            header("X-Device-Token", "dev-ai2")
        }
        assertEquals(HttpStatusCode.OK, disabled.status)
        assertTrue(disabled.bodyAsText().contains("DISABLED"))
        assertEquals(0, mock.callCount)

        val toggleResp = client.post("/admin/ai-analysis") {
            contentType(ContentType.Application.Json)
            setBody("""{"enabled":true}""")
        }
        assertEquals(HttpStatusCode.OK, toggleResp.status)
        assertTrue(toggleResp.bodyAsText().contains("\"enabled\": true") ||
            toggleResp.bodyAsText().contains("\"enabled\":true"))

        val enabled = client.post("/analysis/sessions/sess-ai") {
            header("X-Device-Token", "dev-ai2")
            contentType(ContentType.Application.Json)
            setBody("""{"force":true}""")
        }
        assertEquals(HttpStatusCode.OK, enabled.status)
        val body = enabled.bodyAsText()
        assertTrue(body.contains("\"status\": \"OK\"") || body.contains("\"status\":\"OK\""), body)
        assertTrue(mock.callCount >= 1)

        val report = client.get("/analysis/report?package=com.example.target&from=1690000000000&to=1800000000000") {
            header("X-Device-Token", "dev-ai2")
        }
        assertEquals(HttpStatusCode.OK, report.status)
        assertFalse(report.bodyAsText().isBlank())
    }

    @Test
    fun `admin budget endpoint`() = testApplication {
        environment { config = MapApplicationConfig() }
        application {
            module(testing = true, startAnalysisWorker = false)
        }
        val resp = client.get("/admin/ai-budget")
        assertEquals(HttpStatusCode.OK, resp.status)
        assertTrue(resp.bodyAsText().contains("dailyTokenBudget"))
    }
}

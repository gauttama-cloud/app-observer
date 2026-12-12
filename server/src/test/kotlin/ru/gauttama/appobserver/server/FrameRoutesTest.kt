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
import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FrameRoutesTest {

    @Test
    fun `rejects unmasked frame and accepts masked`() = testApplication {
        environment {
            config = MapApplicationConfig()
        }
        application {
            module(testing = true)
        }

        client.post("/sessions") {
            header("X-Device-Token", "dev-token-abc")
            contentType(ContentType.Application.Json)
            setBody(
                """{"id":"sess-frames","targetPackage":"com.example.app","startedAtMs":1700000000000,"status":"ACTIVE"}""",
            )
        }.let { assertEquals(HttpStatusCode.Created, it.status) }

        val tinyJpeg = Base64.getEncoder().encodeToString(
            byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xD9.toByte()),
        )

        val rejected = client.post("/sessions/sess-frames/frames") {
            header("X-Device-Token", "dev-token-abc")
            contentType(ContentType.Application.Json)
            setBody(
                """
                {"batchId":"fb-1","frames":[{
                  "id":"f-bad","sessionId":"sess-frames","timestampMs":1700000000100,
                  "seq":1,"width":10,"height":10,"mime":"image/jpeg","masked":false,
                  "pixelateBlock":8,"bytesBase64":"$tinyJpeg"
                }]}
                """.trimIndent(),
            )
        }
        assertEquals(HttpStatusCode.Accepted, rejected.status)
        val rejectedBody = rejected.bodyAsText()
        assertTrue(rejectedBody.contains("accepted") && rejectedBody.contains("0"), rejectedBody)
        assertTrue(rejectedBody.contains("rejected"), rejectedBody)

        val ok = client.post("/sessions/sess-frames/frames") {
            header("X-Device-Token", "dev-token-abc")
            contentType(ContentType.Application.Json)
            setBody(
                """
                {"batchId":"fb-2","frames":[{
                  "id":"f-ok","sessionId":"sess-frames","timestampMs":1700000000200,
                  "seq":2,"width":360,"height":780,"mime":"image/jpeg","masked":true,
                  "pixelateBlock":8,"packageName":"com.example.app","screenClass":"Main",
                  "bytesBase64":"$tinyJpeg"
                }]}
                """.trimIndent(),
            )
        }
        assertEquals(HttpStatusCode.Accepted, ok.status)
        val okBody = ok.bodyAsText()
        assertTrue(okBody.contains("accepted") && okBody.contains("1"), okBody)

        val list = client.get("/sessions/sess-frames/frames") {
            header("X-Device-Token", "dev-token-abc")
        }
        assertEquals(HttpStatusCode.OK, list.status)
        assertTrue(list.bodyAsText().contains("f-ok"))
    }
}

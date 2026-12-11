package ru.gauttama.appobserver.spring.contract

import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.http.MediaType
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.post

/**
 * Контрактный скелет совместимости с текущей выгрузкой Eva (Ktor).
 *
 * Ожидаемые коды/тела для sessions/events будут включены в PR3 (ingest).
 * Здесь фиксируем публичный /health и что защищённые пути пока не реализованы
 * как «открытые» (не 2xx без будущей auth) — после появления контроллеров
 * тесты заменят ожидания на полные сценарии из SessionRoutesTest Ktor.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class EvaIngestContractSkeletonTest {
    @Autowired
    lateinit var mockMvc: MockMvc

    @Test
    fun `health is public and matches Ktor shape`() {
        mockMvc.get("/health").andExpect {
            status { isOk() }
            jsonPath("$.status") { value("ok") }
        }
    }

    @Test
    fun `sessions ingest path is reserved for PR3 contract`() {
        // Пока нет контроллера — Spring вернёт 404. Это сознательный якорь:
        // PR3 должен сменить ожидание на 401 (без токена) / 201 (с токеном).
        mockMvc
            .post("/sessions") {
                contentType = MediaType.APPLICATION_JSON
                content =
                    """
                    {
                      "id": "sess-contract-1",
                      "targetPackage": "com.example.target",
                      "startedAtMs": 1700000000000,
                      "status": "ACTIVE"
                    }
                    """.trimIndent()
            }.andExpect {
                status { isNotFound() }
            }
    }

    @Test
    fun `events path shape documented for PR3`() {
        mockMvc
            .post("/sessions/sess-contract-1/events") {
                contentType = MediaType.APPLICATION_JSON
                header("X-Device-Token", "dev-token-abc")
                header("Idempotency-Key", "batch-1")
                content =
                    """
                    {
                      "batchId": "batch-1",
                      "events": [
                        {
                          "id": "evt-1",
                          "sessionId": "sess-contract-1",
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
            }.andExpect {
                status { isNotFound() }
            }
    }
}

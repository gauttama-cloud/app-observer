package ru.gauttama.appobserver.server.ai

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * OpenAI-совместимый чат-completions API (OpenAI, совместимые прокси).
 * Ключ: `OPENAI_API_KEY` (или `LLM_API_KEY`). Базовый URL: `OPENAI_BASE_URL`.
 */
class OpenAiCompatibleLlmProvider(
    private val httpClient: HttpClient,
    private val apiKey: String,
    private val baseUrl: String = System.getenv("OPENAI_BASE_URL")
        ?: "https://api.openai.com/v1",
    private val model: String = System.getenv("OPENAI_MODEL") ?: "gpt-4o-mini",
    private val json: Json = Json { ignoreUnknownKeys = true },
) : LlmProvider {

    override val name: String = "openai-compatible"

    init {
        require(apiKey.isNotBlank()) { "OPENAI_API_KEY / LLM_API_KEY не задан" }
    }

    override suspend fun complete(request: LlmRequest): LlmResponse {
        val response = httpClient.post("$baseUrl/chat/completions") {
            contentType(ContentType.Application.Json)
            header("Authorization", "Bearer $apiKey")
            setBody(
                json.encodeToString(
                    OpenAiChatRequest.serializer(),
                    OpenAiChatRequest(
                        model = model,
                        messages = listOf(
                            OpenAiMessage("system", request.systemPrompt),
                            OpenAiMessage("user", request.userPrompt),
                        ),
                        maxTokens = request.maxTokens,
                        temperature = request.temperature,
                    ),
                ),
            )
        }
        val raw: String = response.body()
        val parsed: OpenAiChatResponse = json.decodeFromString(raw)
        val content = parsed.choices.firstOrNull()?.message?.content.orEmpty()
        return LlmResponse(
            content = content,
            promptTokens = parsed.usage?.promptTokens ?: 0,
            completionTokens = parsed.usage?.completionTokens ?: 0,
        )
    }

    @Serializable
    private data class OpenAiChatRequest(
        val model: String,
        val messages: List<OpenAiMessage>,
        @SerialName("max_tokens") val maxTokens: Int,
        val temperature: Double,
    )

    @Serializable
    private data class OpenAiMessage(
        val role: String,
        val content: String,
    )

    @Serializable
    private data class OpenAiChatResponse(
        val choices: List<OpenAiChoice> = emptyList(),
        val usage: OpenAiUsage? = null,
    )

    @Serializable
    private data class OpenAiChoice(
        val message: OpenAiMessage? = null,
    )

    @Serializable
    private data class OpenAiUsage(
        @SerialName("prompt_tokens") val promptTokens: Int = 0,
        @SerialName("completion_tokens") val completionTokens: Int = 0,
    )
}

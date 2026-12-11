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
 * Anthropic Messages API.
 * Ключ: `ANTHROPIC_API_KEY`. Модель: `ANTHROPIC_MODEL`.
 */
class AnthropicLlmProvider(
    private val httpClient: HttpClient,
    private val apiKey: String,
    private val baseUrl: String = System.getenv("ANTHROPIC_BASE_URL")
        ?: "https://api.anthropic.com",
    private val model: String = System.getenv("ANTHROPIC_MODEL") ?: "claude-3-5-haiku-latest",
    private val json: Json = Json { ignoreUnknownKeys = true },
) : LlmProvider {

    override val name: String = "anthropic"

    init {
        require(apiKey.isNotBlank()) { "ANTHROPIC_API_KEY не задан" }
    }

    override suspend fun complete(request: LlmRequest): LlmResponse {
        val response = httpClient.post("$baseUrl/v1/messages") {
            contentType(ContentType.Application.Json)
            header("x-api-key", apiKey)
            header("anthropic-version", "2023-06-01")
            setBody(
                json.encodeToString(
                    AnthropicRequest.serializer(),
                    AnthropicRequest(
                        model = model,
                        system = request.systemPrompt,
                        maxTokens = request.maxTokens,
                        temperature = request.temperature,
                        messages = listOf(
                            AnthropicMessage("user", request.userPrompt),
                        ),
                    ),
                ),
            )
        }
        val raw: String = response.body()
        val parsed: AnthropicResponse = json.decodeFromString(raw)
        val content = parsed.content.firstOrNull { it.type == "text" }?.text.orEmpty()
        return LlmResponse(
            content = content,
            promptTokens = parsed.usage?.inputTokens ?: 0,
            completionTokens = parsed.usage?.outputTokens ?: 0,
        )
    }

    @Serializable
    private data class AnthropicRequest(
        val model: String,
        val system: String,
        @SerialName("max_tokens") val maxTokens: Int,
        val temperature: Double,
        val messages: List<AnthropicMessage>,
    )

    @Serializable
    private data class AnthropicMessage(
        val role: String,
        val content: String,
    )

    @Serializable
    private data class AnthropicResponse(
        val content: List<AnthropicContentBlock> = emptyList(),
        val usage: AnthropicUsage? = null,
    )

    @Serializable
    private data class AnthropicContentBlock(
        val type: String = "text",
        val text: String = "",
    )

    @Serializable
    private data class AnthropicUsage(
        @SerialName("input_tokens") val inputTokens: Int = 0,
        @SerialName("output_tokens") val outputTokens: Int = 0,
    )
}

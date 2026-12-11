package ru.gauttama.appobserver.server.ai

import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json

/**
 * Создаёт провайдер по `LLM_PROVIDER`: `openai` (по умолчанию), `anthropic`, `mock`.
 * Ключи только из env.
 */
object LlmProviderFactory {

    fun createFromEnv(httpClient: HttpClient? = null): LlmProvider {
        val provider = (System.getenv("LLM_PROVIDER") ?: "openai").lowercase()
        if (provider == "mock") {
            return MockLlmProvider()
        }
        val client = httpClient ?: defaultHttpClient()
        return when (provider) {
            "anthropic" -> AnthropicLlmProvider(
                httpClient = client,
                apiKey = System.getenv("ANTHROPIC_API_KEY").orEmpty(),
            )
            else -> OpenAiCompatibleLlmProvider(
                httpClient = client,
                apiKey = System.getenv("OPENAI_API_KEY")
                    ?: System.getenv("LLM_API_KEY").orEmpty(),
            )
        }
    }

    fun defaultHttpClient(): HttpClient = HttpClient(CIO) {
        install(ContentNegotiation) {
            json(Json { ignoreUnknownKeys = true })
        }
    }
}

package ru.gauttama.appobserver.server.ai

import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/**
 * Кэш ответов LLM по SHA-256 хэшу входа (system + user prompt).
 */
class AnalysisCache(
    private val maxEntries: Int = 512,
) {
    private val store = ConcurrentHashMap<String, LlmResponse>()

    fun get(inputHash: String): LlmResponse? = store[inputHash]

    fun put(inputHash: String, response: LlmResponse) {
        if (store.size >= maxEntries) {
            val first = store.keys.firstOrNull()
            if (first != null) store.remove(first)
        }
        store[inputHash] = response
    }

    fun clear() = store.clear()

    fun size(): Int = store.size

    companion object {
        fun hashInput(systemPrompt: String, userPrompt: String): String {
            val digest = MessageDigest.getInstance("SHA-256")
            val bytes = digest.digest("$systemPrompt\n---\n$userPrompt".toByteArray(Charsets.UTF_8))
            return bytes.joinToString("") { "%02x".format(it) }
        }
    }
}

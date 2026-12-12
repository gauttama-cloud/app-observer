package ru.gauttama.appobserver.server.distribution.messenger

/** Укорачивает chat id для логов/ответов API (не полный идентификатор). */
object ChatIdMasker {
    fun mask(chatId: String?): String {
        if (chatId.isNullOrBlank()) return "***"
        val trimmed = chatId.trim()
        if (trimmed.length <= 4) return "***"
        return "***${trimmed.takeLast(4)}"
    }
}

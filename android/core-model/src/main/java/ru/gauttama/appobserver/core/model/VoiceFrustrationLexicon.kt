package ru.gauttama.appobserver.core.model

/**
 * Локальный детектор «голосового раздражения» по коротким мат-маркерам.
 *
 * Важно: вызывающий код **не должен** сохранять/логировать исходный текст —
 * только факт срабатывания. Здесь нет сети и нет персистенции.
 */
object VoiceFrustrationLexicon {

    /**
     * Нормализованные стемы/токены (нижний регистр, латиница→кириллица не нужна).
     * Список намеренно короткий: достаточно сигнала, без хранения фраз.
     */
    private val STEMS: Set<String> = setOf(
        "бля",
        "блять",
        "блядь",
        "сука",
        "суки",
        "хуй",
        "хуя",
        "хуе",
        "хуи",
        "пизд",
        "ебать",
        "ебан",
        "ёб",
        "еб",
        "нахуй",
        "нахер",
        "пиздец",
        "заеб",
        "охуе",
        "мудак",
        "гавно",
        "говн",
    )

    private val tokenRegex = Regex("""[\p{L}\p{Nd}]+""", RegexOption.IGNORE_CASE)

    /**
     * @return true, если в [utterance] есть маркер раздражения.
     * Исходная строка никуда не копируется вызывающим кодом после проверки.
     */
    fun matches(utterance: String?): Boolean {
        if (utterance.isNullOrBlank()) return false
        val lower = utterance.lowercase()
        for (match in tokenRegex.findAll(lower)) {
            val token = match.value
            if (tokenHits(token)) return true
        }
        // Слипшиеся формы без пробелов: «нубля» / «этопиздец»
        return STEMS.any { stem -> lower.contains(stem) && stem.length >= 3 }
    }

    private fun tokenHits(token: String): Boolean {
        if (token in STEMS) return true
        // Префиксный матч по стемам длиной ≥ 3 (ебан*, пизд*, хуе*, …)
        return STEMS.any { stem -> stem.length >= 3 && token.startsWith(stem) }
    }
}

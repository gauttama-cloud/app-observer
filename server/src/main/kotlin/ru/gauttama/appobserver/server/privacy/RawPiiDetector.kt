package ru.gauttama.appobserver.server.privacy

/**
 * Детектор сырого ПДн в тексте, который уже должен быть замаскирован.
 * При срабатывании запрос в LLM блокируется; в лог пишется только тип находки, без значения.
 */
object RawPiiDetector {

    enum class FindingType {
        DIGIT,
        EMAIL,
        PHONE,
        CARD,
        TOKEN,
        URL_QUERY_VALUE,
        LABELED_NAME,
        ADDRESS,
    }

    data class Finding(val type: FindingType)

    private val emailRegex = Regex(
        """[A-Za-z0-9._%+\-]+@[A-Za-z0-9.\-]+\.[A-Za-z]{2,}""",
    )
    private val phoneRegex = Regex(
        """(?<!\d)(?:\+?\d[\d\-\s()]{7,}\d)(?!\d)""",
    )
    private val cardRegex = Regex(
        """(?<!\d)(?:\d[ \-]*){13,19}(?!\d)""",
    )
    private val jwtOrTokenRegex = Regex(
        """(?i)\b(?:Bearer\s+)?([A-Za-z0-9_\-]{20,}(?:\.[A-Za-z0-9_\-]{10,}){1,2})\b""",
    )
    private val urlQueryValueRegex = Regex(
        """https?://\S+\?[^&\s]*=(?!\[REDACTED\])[^&\s#]+""",
        RegexOption.IGNORE_CASE,
    )
    private val labeledNameRegex = Regex(
        """(?Ui)\b(?:фио|имя|фамилия|name|full[_ ]?name)\b\s*[:=]\s*(?!\[REDACTED\])[\p{L}][\p{L}\-]{1,}""",
    )
    private val addressRegex = Regex(
        """(?Ui)\b(?:ул\.?|улица|пр-т|проспект)\b\s+(?!\[REDACTED\])[\p{L}]""",
    )

    /**
     * Возвращает список типов находок без самих значений.
     * Цифры (кроме уже заменённых на `#`) считаются сырым ПДн.
     */
    fun findRawPii(text: String): List<Finding> {
        if (text.isEmpty()) return emptyList()
        val findings = mutableListOf<Finding>()
        if (text.any { it.isDigit() }) {
            findings += Finding(FindingType.DIGIT)
        }
        if (emailRegex.containsMatchIn(text)) {
            findings += Finding(FindingType.EMAIL)
        }
        if (phoneRegex.containsMatchIn(text)) {
            findings += Finding(FindingType.PHONE)
        }
        if (cardRegex.containsMatchIn(text)) {
            findings += Finding(FindingType.CARD)
        }
        if (jwtOrTokenRegex.containsMatchIn(text)) {
            findings += Finding(FindingType.TOKEN)
        }
        if (urlQueryValueRegex.containsMatchIn(text)) {
            findings += Finding(FindingType.URL_QUERY_VALUE)
        }
        if (labeledNameRegex.containsMatchIn(text)) {
            findings += Finding(FindingType.LABELED_NAME)
        }
        if (addressRegex.containsMatchIn(text)) {
            findings += Finding(FindingType.ADDRESS)
        }
        return findings
    }

    fun hasRawPii(text: String): Boolean = findRawPii(text).isNotEmpty()
}

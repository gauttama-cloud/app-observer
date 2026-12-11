package ru.gauttama.appobserver.server.privacy

/**
 * Повторное маскирование на сервере перед отправкой в LLM.
 * В модель уходят только уже замаскированные данные; этот слой — защита на случай
 * обхода клиентского маскировщика.
 *
 * Порядок совпадает с Android [PiiMasker]:
 * email, URL-параметры, токены/пароли, карты, телефоны, адреса, ФИО,
 * затем все оставшиеся цифры → `#`.
 */
object ServerPiiMasker {
    const val REDACTED = "[REDACTED]"

    private val emailRegex = Regex(
        """[A-Za-z0-9._%+\-]+@[A-Za-z0-9.\-]+\.[A-Za-z]{2,}""",
    )
    private val urlWithQueryRegex = Regex(
        """https?://\S+\?\S+""",
        RegexOption.IGNORE_CASE,
    )
    private val cardRegex = Regex(
        """(?<!\d)(?:\d[ \-]*){13,19}(?!\d)""",
    )
    private val phoneRegex = Regex(
        """(?<!\d)(?:\+?\d[\d\-\s()]{7,}\d)(?!\d)""",
    )
    private val jwtOrTokenRegex = Regex(
        """(?i)\b(?:Bearer\s+)?([A-Za-z0-9_\-]{20,}(?:\.[A-Za-z0-9_\-]{10,}){1,2})\b""",
    )
    private val passwordAssignmentRegex = Regex(
        """(?i)\b(password|passwd|pwd|pass|secret|token|api[_-]?key|auth)\b\s*[:=]\s*([^\s,;}"']+)""",
    )
    private val addressHintRegex = Regex(
        """(?Ui)(?:^|[^\p{L}])((?:ул\.?|улица|пр-т|проспект|пер\.?|переулок|д\.?|дом|кв\.?|квартира|стр\.?|корп\.?)\b[^\n,]{0,80})""",
    )
    private val fioLabeledRegex = Regex(
        """(?Ui)(?:^|[^\p{L}])((?:фио|ф\.?\s*и\.?\s*о\.?|имя|фамилия|отчество|name|full[_ ]?name)\b\s*[:=]?\s*)([\p{L}][\p{L}\-]{1,}(?:\s+[\p{L}][\p{L}\-]{1,}){0,3})""",
    )
    private val digitRegex = Regex("""\d""")

    fun maskText(text: String?): String? {
        if (text.isNullOrEmpty()) return text
        var result = text
        result = emailRegex.replace(result, REDACTED)
        result = urlWithQueryRegex.replace(result) { match -> maskUrlQuery(match.value) }
        result = passwordAssignmentRegex.replace(result) { match ->
            "${match.groupValues[1]}=$REDACTED"
        }
        result = jwtOrTokenRegex.replace(result, REDACTED)
        result = cardRegex.replace(result) { match -> maskDigitsPreservingLength(match.value) }
        result = phoneRegex.replace(result) { match -> maskDigitsPreservingLength(match.value) }
        result = addressHintRegex.replace(result) { match ->
            val prefix = match.value.removeSuffix(match.groupValues[1])
            prefix + REDACTED
        }
        result = fioLabeledRegex.replace(result) { match ->
            val whole = match.value
            val labeled = match.groupValues[1]
            val name = match.groupValues[2]
            whole.replace(labeled + name, labeled.trimEnd() + "=$REDACTED")
        }
        result = digitRegex.replace(result, "#")
        return result
    }

    fun maskPayload(payloadJson: String): String = maskText(payloadJson) ?: ""

    fun maskDigitsPreservingLength(value: String): String =
        buildString(value.length) {
            for (ch in value) {
                append(if (ch.isDigit()) '#' else ch)
            }
        }

    private fun maskUrlQuery(url: String): String {
        val q = url.indexOf('?')
        if (q < 0) return url
        val base = url.substring(0, q + 1)
        val query = url.substring(q + 1).trimEnd(')', ',', '.', ';')
        val trailing = url.substring(q + 1 + query.length)
        val masked = query.split('&').joinToString("&") { part ->
            val eq = part.indexOf('=')
            if (eq <= 0) {
                REDACTED
            } else {
                part.substring(0, eq + 1) + REDACTED
            }
        }
        return base + masked + trailing
    }
}

package ru.gauttama.appobserver.core.model

/**
 * Маскирование текстовых полей **до записи в Room** (приоритет выше throttle/выгрузки).
 *
 * Порядок:
 * 1) структурированные ПДн (email, URL-параметры, карты, телефоны, токены, адреса, ФИО);
 * 2) все оставшиеся цифры → `#` (длина сохраняется).
 *
 * Android ICU **не поддерживает** inline-флаг `U` (`(?U)` / `(?Ui)` → PatternSyntaxException
 * → ExceptionInInitializerError при первом maskText, краш Старт на Realme).
 *
 * Для кириллицы: `(?iu)` = CASE_INSENSITIVE + UNICODE_CASE (строчная `u`, не `U`).
 * Границы слов — через `\p{L}` / lookahead, не `\b` (ASCII-only без UNICODE_CHARACTER_CLASS).
 * Lookbehind только фиксированной длины (`(?<!\d)`).
 *
 * Email: кроме классического `a@b.c` ловим OCR/калькуляторные варианты
 * (`user@test,com`, пробелы вокруг `@`, `user@examplecom`) и частичный набор.
 */
object PiiMasker {
    const val REDACTED = "[REDACTED]"
    @Deprecated("Use REDACTED", ReplaceWith("REDACTED"))
    const val MASK = REDACTED

    /** Lookahead «конец слова» без (?U)/\b. */
    private const val WORD_END = """(?=[^\p{L}]|$)"""

    /**
     * Классический и «грязный» email:
     * - `user@example.com`
     * - `user @ example.com` / `user@ example.com`
     * - `user@example,com` / `user@example;com` (точка → запятая/др. в OCR)
     * - `user@examplecom` (склеенный TLD без разделителя, частые зоны)
     */
    private val emailRegex = Regex(
        """(?i)[A-Za-z0-9._%+\-]{1,64}\s*@\s*(?:""" +
            // domain.label(.|,|;|:|·|space)tld
            """[A-Za-z0-9][A-Za-z0-9\-_]{0,62}(?:\s*[.,;:·]\s*[A-Za-z0-9][A-Za-z0-9\-_]{0,62})+""" +
            """|""" +
            // glued domain+tld without separator (examplecom)
            """[A-Za-z0-9][A-Za-z0-9\-_]{0,48}(?:com|org|net|ru|io|co|me|info|biz|edu|gov|uk|de|fr|es|it|nl|pl|ua|by|kz|xyz|app|dev)""" +
            """)""",
    )

    /**
     * Частичный/набираемый email (view_text_changed посимвольно):
     * `u@`, `user@`, `user@e`, `user@ex`, `@ex.com` и т.п.
     * Срабатывает после [emailRegex], чтобы не дублировать.
     */
    private val emailPartialRegex = Regex(
        """(?i)(?:""" +
            // local@… (домен может быть ещё коротким)
            """[A-Za-z0-9._%+\-]{1,64}\s*@\s*[A-Za-z0-9._%+\-,;:·]*[A-Za-z0-9]""" +
            """|""" +
            // local@ в конце (только что нажали @)
            """[A-Za-z0-9._%+\-]{1,64}\s*@""" +
            """|""" +
            // @domain…
            """@\s*[A-Za-z0-9][A-Za-z0-9._%+\-,;:·]{0,253}""" +
            """)""",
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
    // (?iu) — кириллический IGNORE_CASE без запрещённого (?U)
    private val addressHintRegex = Regex(
        """(?iu)(?:^|[^\p{L}])((?:ул\.?|улица|пр-т|проспект|пер\.?|переулок|д\.?|дом|кв\.?|квартира|стр\.?|корп\.?)$WORD_END[^\n,]{0,80})""",
    )
    private val fioLabeledRegex = Regex(
        """(?iu)(?:^|[^\p{L}])((?:фио|ф\.?\s*и\.?\s*о\.?|имя|фамилия|отчество|name|full[_ ]?name)$WORD_END\s*[:=]?\s*)([\p{L}][\p{L}\-]{1,}(?:\s+[\p{L}][\p{L}\-]{1,}){0,3})""",
    )
    private val digitRegex = Regex("""\d""")

    /**
     * Строки паттернов для регрессии Android ICU (нет флага U).
     * Вызов также прогревает `<clinit>` объекта.
     */
    fun patternSourcesForCompatCheck(): List<String> = listOf(
        emailRegex.pattern,
        emailPartialRegex.pattern,
        urlWithQueryRegex.pattern,
        cardRegex.pattern,
        phoneRegex.pattern,
        jwtOrTokenRegex.pattern,
        passwordAssignmentRegex.pattern,
        addressHintRegex.pattern,
        fioLabeledRegex.pattern,
        digitRegex.pattern,
    )

    fun maskText(text: String?): String? {
        if (text.isNullOrEmpty()) return text
        var result = text
        result = emailRegex.replace(result, REDACTED)
        result = emailPartialRegex.replace(result, REDACTED)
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

package ru.gauttama.appobserver.core.model

/**
 * Маскирование ПДн по умолчанию (кроме уже покрытых [PasswordMasker]).
 * Каркас: эвристики по телефону, email, картам.
 */
object PiiMasker {
    const val MASK = "[REDACTED]"

    private val emailRegex = Regex("""[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}""")
    private val phoneRegex = Regex("""(?<!\d)(?:\+?\d[\d\-\s()]{8,}\d)""")
    private val cardRegex = Regex("""(?<!\d)(?:\d[ -]*?){13,19}(?!\d)""")

    fun maskText(text: String?): String? {
        if (text.isNullOrEmpty()) return text
        return text
            .replace(emailRegex, MASK)
            .replace(cardRegex, MASK)
            .replace(phoneRegex, MASK)
    }
}

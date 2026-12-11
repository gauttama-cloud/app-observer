package ru.gauttama.appobserver.core.model

/**
 * Маскирование чувствительных полей (пароли) перед записью в журнал.
 *
 * Accessibility часто отдаёт текст из password-полей как пустую строку,
 * но при наличии текста / подсказок о типе поля подменяем значение на маску.
 */
object PasswordMasker {
    const val MASK = "********"

    private val passwordHints = listOf(
        "password",
        "passwd",
        "пароль",
        "пин",
        "pin",
        "secret",
        "passcode",
    )

    fun isPasswordField(
        isPassword: Boolean,
        hintText: String? = null,
        contentDescription: String? = null,
        viewId: String? = null,
    ): Boolean {
        if (isPassword) return true
        val haystack = listOfNotNull(hintText, contentDescription, viewId)
            .joinToString(" ")
            .lowercase()
        return passwordHints.any { haystack.contains(it) }
    }

    fun maskIfNeeded(
        text: String?,
        isPassword: Boolean,
        hintText: String? = null,
        contentDescription: String? = null,
        viewId: String? = null,
    ): String? {
        if (text == null) return null
        return if (isPasswordField(isPassword, hintText, contentDescription, viewId)) {
            MASK
        } else {
            text
        }
    }
}

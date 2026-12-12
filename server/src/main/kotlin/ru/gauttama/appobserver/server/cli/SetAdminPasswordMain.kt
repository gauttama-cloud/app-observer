package ru.gauttama.appobserver.server.cli

import ru.gauttama.appobserver.server.security.AdminPasswordAuth
import java.io.BufferedReader
import java.io.InputStreamReader

/**
 * Читает пароль одной строкой со stdin (без эха — оболочка скрипта) и печатает только bcrypt-хэш.
 * Не логирует пароль. Вызывается из scripts/set-admin-password.sh.
 */
fun main() {
    val password = BufferedReader(InputStreamReader(System.`in`)).readLine()
        ?: error("empty stdin")
    require(password.isNotEmpty()) { "password must not be empty" }
    // Только хэш в stdout — пароль никуда не пишем.
    print(AdminPasswordAuth.hashPassword(password))
}

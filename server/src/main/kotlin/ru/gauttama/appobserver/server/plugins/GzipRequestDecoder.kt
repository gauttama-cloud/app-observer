package ru.gauttama.appobserver.server.plugins

import io.ktor.http.HttpHeaders
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.header
import io.ktor.server.request.receive
import io.ktor.server.request.receiveChannel
import io.ktor.utils.io.jvm.javaio.toInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.util.zip.GZIPInputStream

val GzipRequestJson: Json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

/**
 * Принимает JSON как есть или с `Content-Encoding: gzip` (как шлёт Android-клиент).
 *
 * GZIP + blocking InputStream нельзя крутить на Netty event loop
 * (Ktor ProhibitParking → 500). Читаем на [Dispatchers.IO].
 */
suspend inline fun <reified T> ApplicationCall.receiveJsonMaybeGzip(): T {
    val encoding = request.header(HttpHeaders.ContentEncoding).orEmpty()
    if (!encoding.contains("gzip", ignoreCase = true)) {
        return receive()
    }
    val channel = receiveChannel()
    val text = withContext(Dispatchers.IO) {
        GZIPInputStream(channel.toInputStream()).bufferedReader(Charsets.UTF_8).use { it.readText() }
    }
    return GzipRequestJson.decodeFromString(text)
}

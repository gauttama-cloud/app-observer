package ru.gauttama.appobserver.server.db

import org.jetbrains.exposed.sql.SortOrder
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.transactions.transaction
import ru.gauttama.appobserver.server.models.FrameMetaDto
import ru.gauttama.appobserver.server.models.MaskedFrameUploadDto
import java.io.File
import java.util.Base64

object FrameRepository {
    fun framesEnabled(): Boolean {
        if (System.getenv("ENABLE_SESSION_FRAMES")?.equals("true", ignoreCase = true) == true) {
            return true
        }
        // Локальные/CI тесты Ktor module(testing=true) — без влияния на прод.
        return System.getProperty("app.observer.testing") == "true"
    }

    fun storageDir(): File {
        val path = System.getenv("FRAME_STORAGE_DIR")?.takeIf { it.isNotBlank() }
            ?: System.getProperty("java.io.tmpdir") + "/app-observer-frames"
        return File(path).also { it.mkdirs() }
    }

    fun insertMaskedFrame(sessionId: String, frame: MaskedFrameUploadDto): FrameMetaDto {
        require(frame.masked) { "Кадр без masked=true отклонён" }
        require(frame.sessionId == sessionId) { "sessionId в теле не совпадает с путём" }
        val bytes = Base64.getDecoder().decode(frame.bytesBase64)
        require(bytes.isNotEmpty()) { "пустой кадр" }
        // Лимит одного кадра ~250 КБ после сжатия дефолтной политики.
        require(bytes.size <= 512 * 1024) { "кадр слишком большой (${bytes.size} байт)" }

        val relative = "$sessionId/${frame.id}.bin"
        val file = File(storageDir(), relative)
        file.parentFile?.mkdirs()
        file.writeBytes(bytes)

        val now = System.currentTimeMillis()
        return transaction {
            SessionFramesTable.insert {
                it[id] = frame.id
                it[SessionFramesTable.sessionId] = sessionId
                it[timestampMs] = frame.timestampMs
                it[seq] = frame.seq
                it[width] = frame.width
                it[height] = frame.height
                it[mime] = frame.mime
                it[masked] = true
                it[pixelateBlock] = frame.pixelateBlock
                it[packageName] = frame.packageName
                it[screenClass] = frame.screenClass
                it[storagePath] = relative
                it[inlineBytes] = null
                it[createdAtMs] = now
            }
            FrameMetaDto(
                id = frame.id,
                sessionId = sessionId,
                timestampMs = frame.timestampMs,
                seq = frame.seq,
                width = frame.width,
                height = frame.height,
                mime = frame.mime,
                masked = true,
                pixelateBlock = frame.pixelateBlock,
                packageName = frame.packageName,
                screenClass = frame.screenClass,
            )
        }
    }

    fun listFrames(sessionId: String): List<FrameMetaDto> = transaction {
        SessionFramesTable.selectAll()
            .where {
                (SessionFramesTable.sessionId eq sessionId) and (SessionFramesTable.masked eq true)
            }
            .orderBy(SessionFramesTable.seq to SortOrder.ASC, SessionFramesTable.timestampMs to SortOrder.ASC)
            .map { row ->
                FrameMetaDto(
                    id = row[SessionFramesTable.id],
                    sessionId = row[SessionFramesTable.sessionId],
                    timestampMs = row[SessionFramesTable.timestampMs],
                    seq = row[SessionFramesTable.seq],
                    width = row[SessionFramesTable.width],
                    height = row[SessionFramesTable.height],
                    mime = row[SessionFramesTable.mime],
                    masked = row[SessionFramesTable.masked],
                    pixelateBlock = row[SessionFramesTable.pixelateBlock],
                    packageName = row[SessionFramesTable.packageName],
                    screenClass = row[SessionFramesTable.screenClass],
                )
            }
    }

    fun readFrameBytes(sessionId: String, frameId: String): Pair<String, ByteArray>? = transaction {
        val row = SessionFramesTable.selectAll()
            .where {
                (SessionFramesTable.sessionId eq sessionId) and
                    (SessionFramesTable.id eq frameId) and
                    (SessionFramesTable.masked eq true)
            }
            .firstOrNull() ?: return@transaction null
        val mime = row[SessionFramesTable.mime]
        val inline = row[SessionFramesTable.inlineBytes]
        if (inline != null && inline.isNotEmpty()) return@transaction mime to inline
        val path = row[SessionFramesTable.storagePath] ?: return@transaction null
        val file = File(storageDir(), path)
        if (!file.isFile) return@transaction null
        mime to file.readBytes()
    }
}

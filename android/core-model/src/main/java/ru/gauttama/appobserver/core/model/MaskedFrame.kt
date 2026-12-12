package ru.gauttama.appobserver.core.model

/**
 * Конверт замаскированного кадра для выгрузки.
 * [masked] обязан быть true — сервер отвергает иначе.
 */
data class MaskedFrame(
    val id: String,
    val sessionId: String,
    val timestampMs: Long,
    val seq: Long,
    val width: Int,
    val height: Int,
    val mime: String = MIME_JPEG,
    val masked: Boolean,
    val pixelateBlock: Int,
    val packageName: String? = null,
    val screenClass: String? = null,
    /** JPEG/WebP байты уже после маскирования. */
    val bytes: ByteArray,
) {
    init {
        require(masked) { "Кадр без masked=true нельзя выгружать" }
        require(bytes.isNotEmpty()) { "пустой кадр" }
    }

    companion object {
        const val MIME_JPEG = "image/jpeg"
        const val EVENT_TYPE_CAPTURED = "masked_frame_captured"
        const val EVENT_TYPE_SKIPPED = "masked_frame_skipped"
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is MaskedFrame) return false
        return id == other.id && sessionId == other.sessionId && timestampMs == other.timestampMs
    }

    override fun hashCode(): Int = id.hashCode()
}

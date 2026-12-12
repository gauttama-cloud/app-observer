package ru.gauttama.appobserver.core.model

/**
 * Политика пассивного захвата **замаскированных** кадров экрана.
 *
 * Жёсткие правила:
 * - opt-in ([ConsentState.screenCaptureOptIn]), по умолчанию выкл;
 * - наблюдатель ничего не нажимает — только MediaProjection VirtualDisplay;
 * - маскирование ПДн/цифр на устройстве **до** уменьшения разрешения и до выгрузки;
 * - без `masked=true` кадр не уходит на сервер;
 * - универсально для любого Android-приложения (без привязки к пакету).
 *
 * Оценка объёма (ориентир, экран ~1080×2400, типичный UI-прогон):
 *
 * | Режим | Кадр | Кадров/мин | МБ/мин |
 * |---|---|---|---|
 * | Наивный 1080p JPEG q70 @ 1 fps | ~180–220 КБ | 60 | ~11–13 |
 * | 480w JPEG q55 @ 1 fps + pixelate | ~28–40 КБ | 60 | ~1.7–2.4 |
 * | **Дефолт: 360w JPEG q45, событие+потолок 0.5 fps, skip-dupe** | **~10–18 КБ** | **~10–20** | **~0.15–0.35** |
 * | WebP q50 вместо JPEG (настраиваемо) | −25–35% к кадру | те же | ~0.10–0.25 |
 * | Дельта-кадры (не дефолт) | ключ+дифф | сложный seek | ещё −30–50% ценой CPU/UX |
 *
 * Читаемость для начальства при дефолте: layout, смена экранов, маркеры тапов и
 * тайминги на таймлайне — ок; подписи кнопок — силуэт/угадывание, не OCR;
 * цифры и ПДн — намеренно нечитаемы.
 */
data class MaskedFramePolicy(
    /**
     * Потолок частоты при «тишине» UI (кадры/с).
     * Основной режим — событийный; этот потолок страхует от дыр в live-экране.
     */
    val maxFps: Float = 0.5f,
    /** Кадр при смене окна / screenClass. */
    val captureOnWindowChange: Boolean = true,
    /** Кадр после жеста оператора (tap/swipe/scroll/back) — для синхрона с таймлайном. */
    val captureOnGesture: Boolean = true,
    /**
     * Пропуск почти одинаковых кадров (average-hash).
     * Экономия 30–70% на статичных экранах; настраиваемо.
     */
    val skipNearDuplicate: Boolean = true,
    /** Порог Hamming distance для average-hash 8×8 (0 = только идентичные). */
    val nearDuplicateHammingMax: Int = 5,
    /** Макс. ширина после маскирования (даунскейл). */
    val maxWidthPx: Int = 360,
    /** JPEG quality 30–80. WebP — отдельно через [preferWebp]. */
    val jpegQuality: Int = 45,
    /** Если true и устройство умеет — WebP (~−30% к размеру). По умолчанию JPEG (проще в UI). */
    val preferWebp: Boolean = false,
    val webpQuality: Int = 50,
    /**
     * Блок пикселизации **после** даунскейла (добивка мелкого текста).
     * Основная маска ПДн/цифр — до даунскейла ([redactPasswordBounds] + digit pass).
     */
    val pixelateBlockPx: Int = 8,
    /** Закрашивать bounds password/sensitive полей из a11y **до** даунскейла. */
    val redactPasswordBounds: Boolean = true,
    /**
     * Грубый pass по ярким «цифроподобным» контрастным пятнам до даунскейла
     * (без OCR). Настраиваемо; по умолчанию вкл.
     */
    val redactDigitLikeRegions: Boolean = true,
    val localTtlMs: Long = 24L * 60 * 60 * 1000,
    val recommendedServerRetentionDays: Int = 7,
) {
    init {
        require(maxFps > 0f && maxFps <= 5f) { "maxFps must be in (0, 5]" }
        require(maxWidthPx in 160..1080) { "maxWidthPx out of range" }
        require(jpegQuality in 30..80) { "jpegQuality out of safe range" }
        require(webpQuality in 30..80) { "webpQuality out of safe range" }
        require(pixelateBlockPx in 4..32) { "pixelateBlockPx out of safe range" }
        require(nearDuplicateHammingMax in 0..16) { "nearDuplicateHammingMax out of range" }
    }

    val minIntervalMs: Long get() = (1000f / maxFps).toLong().coerceAtLeast(200L)

    companion object {
        /** Обоснованный дефолт для демо начальству при малом объёме. */
        val DEFAULT = MaskedFramePolicy()

        /** Более чёткий режим (если Ilia поднимет бюджет трафика). */
        val SHARPER = MaskedFramePolicy(
            maxFps = 1f,
            maxWidthPx = 480,
            jpegQuality = 55,
            pixelateBlockPx = 8,
        )

        /** Минимальный режим (только события, жёстче сжатие). */
        val MINIMAL = MaskedFramePolicy(
            maxFps = 0.25f,
            maxWidthPx = 270,
            jpegQuality = 40,
            captureOnGesture = true,
            captureOnWindowChange = true,
            preferWebp = true,
        )
    }
}

package ru.gauttama.appobserver.collector.voice

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import androidx.annotation.RequiresApi
import ru.gauttama.appobserver.core.model.VoiceFrustrationLexicon
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/**
 * On-device слушатель маркеров голосового раздражения.
 *
 * - Только [SpeechRecognizer.createOnDeviceSpeechRecognizer] (API 31+).
 * - Облако / сеть не используются; при недоступности on-device — [Availability.UNSUPPORTED].
 * - Распознанный текст и аудио **не** сохраняются и не логируются:
 *   наружу уходит только факт срабатывания через [Listener.onFrustration].
 */
class VoiceFrustrationMonitor(
    private val context: Context,
    private val mainHandler: Handler = Handler(Looper.getMainLooper()),
) {
    enum class Availability {
        READY,
        /** On-device API отсутствует (API < 31 или нет offline-модели). Без облачных обходов. */
        UNSUPPORTED,
    }

    fun interface Listener {
        fun onFrustration(detectedAtMs: Long)
    }

    private val running = AtomicBoolean(false)
    private var recognizer: SpeechRecognizer? = null
    private var listener: Listener? = null
    private var restartPosted = false

    fun availability(): Availability {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return Availability.UNSUPPORTED
        return if (SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) {
            Availability.READY
        } else {
            Availability.UNSUPPORTED
        }
    }

    fun start(listener: Listener) {
        if (availability() != Availability.READY) {
            Log.i(TAG, "voice_frustration: on-device unavailable (no cloud fallback)")
            return
        }
        this.listener = listener
        if (!running.compareAndSet(false, true)) return
        mainHandler.post { ensureRecognizerAndListen() }
    }

    fun stop() {
        running.set(false)
        listener = null
        restartPosted = false
        mainHandler.post {
            val r = recognizer
            recognizer = null
            if (r != null) {
                runCatching { r.stopListening() }
                runCatching { r.cancel() }
                runCatching { r.destroy() }
            }
        }
    }

    private fun ensureRecognizerAndListen() {
        if (!running.get()) return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            running.set(false)
            return
        }
        if (recognizer == null) {
            val created = createOnDeviceOrNull()
            if (created == null) {
                Log.w(TAG, "voice_frustration: createOnDeviceSpeechRecognizer failed")
                running.set(false)
                return
            }
            created.setRecognitionListener(buildListener())
            recognizer = created
        }
        startListeningLocked()
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun createOnDeviceOrNull(): SpeechRecognizer? =
        runCatching { SpeechRecognizer.createOnDeviceSpeechRecognizer(context) }.getOrNull()

    private fun startListeningLocked() {
        val r = recognizer ?: return
        if (!running.get()) return
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale("ru", "RU"))
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            // Явно предпочитаем offline; createOnDevice уже on-device.
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        }
        runCatching { r.startListening(intent) }
            .onFailure { Log.w(TAG, "voice_frustration: startListening failed: ${it.message}") }
    }

    private fun buildListener(): RecognitionListener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) = Unit
        override fun onBeginningOfSpeech() = Unit
        override fun onRmsChanged(rmsdB: Float) = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEndOfSpeech() = Unit
        override fun onEvent(eventType: Int, params: Bundle?) = Unit

        override fun onPartialResults(partialResults: Bundle?) {
            considerResults(partialResults, final = false)
        }

        override fun onResults(results: Bundle?) {
            considerResults(results, final = true)
            scheduleRestart()
        }

        override fun onError(error: Int) {
            // Не логируем детали распознавания; только код для диагностики.
            if (error != SpeechRecognizer.ERROR_CLIENT &&
                error != SpeechRecognizer.ERROR_RECOGNIZER_BUSY
            ) {
                Log.i(TAG, "voice_frustration: recognizer error=$error")
            }
            scheduleRestart()
        }
    }

    private fun considerResults(bundle: Bundle?, final: Boolean) {
        if (!running.get()) return
        val texts = bundle
            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            .orEmpty()
        var hit = false
        for (text in texts) {
            if (VoiceFrustrationLexicon.matches(text)) {
                hit = true
                break
            }
        }
        // Текст намеренно не сохраняем и не пишем в Log.
        if (hit) {
            val at = System.currentTimeMillis()
            listener?.onFrustration(at)
            if (!final) {
                // После срабатывания на partial — перезапуск, чтобы не дублировать пачку.
                scheduleRestart(immediate = true)
            }
        }
    }

    private fun scheduleRestart(immediate: Boolean = false) {
        if (!running.get() || restartPosted) return
        restartPosted = true
        val delay = if (immediate) 50L else 350L
        mainHandler.postDelayed({
            restartPosted = false
            if (!running.get()) return@postDelayed
            runCatching { recognizer?.cancel() }
            startListeningLocked()
        }, delay)
    }

    companion object {
        private const val TAG = "VoiceFrustration"
    }
}

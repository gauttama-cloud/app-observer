package ru.gauttama.appobserver.collector.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import ru.gauttama.appobserver.core.model.EventSource
import ru.gauttama.appobserver.core.model.ObserverEvent
import java.util.Locale
import java.util.UUID

/**
 * Заглушка голосового коллектора (opt-in, выключен по умолчанию).
 * Постоянная запись звука не ведётся — только разовое распознавание по явному действию
 * при включённом consent.voiceOptIn.
 */
class VoiceCommentCollector(
    private val context: Context,
) {
    fun isAvailable(): Boolean = SpeechRecognizer.isRecognitionAvailable(context)

    /**
     * Однократное распознавание. Возвращает событие VOICE с расшифровкой
     * или завершается без эмита при ошибке/отмене.
     */
    fun recognizeOnce(sessionId: String): Flow<ObserverEvent> = callbackFlow {
        if (!isAvailable()) {
            Log.w(TAG, "SpeechRecognizer недоступен на устройстве")
            close()
            return@callbackFlow
        }

        val recognizer = SpeechRecognizer.createSpeechRecognizer(context)
        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) = Unit
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() = Unit
            override fun onPartialResults(partialResults: Bundle?) = Unit
            override fun onEvent(eventType: Int, params: Bundle?) = Unit

            override fun onError(error: Int) {
                Log.w(TAG, "SpeechRecognizer error=$error")
                close()
            }

            override fun onResults(results: Bundle?) {
                val texts = results
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    .orEmpty()
                val transcript = texts.firstOrNull().orEmpty()
                val payload = buildJsonObject {
                    put("transcript", transcript)
                    put("alternatives", texts.joinToString("|"))
                    put("stub", true)
                }.toString()
                trySend(
                    ObserverEvent(
                        id = UUID.randomUUID().toString(),
                        sessionId = sessionId,
                        timestampMs = System.currentTimeMillis(),
                        source = EventSource.VOICE,
                        type = "voice_comment",
                        payloadJson = payload,
                    ),
                )
                close()
            }
        })

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
        }
        recognizer.startListening(intent)

        awaitClose {
            runCatching { recognizer.stopListening() }
            runCatching { recognizer.destroy() }
        }
    }

    companion object {
        private const val TAG = "VoiceCommentCollector"
    }
}

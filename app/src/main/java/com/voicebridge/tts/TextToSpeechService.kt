package com.voicebridge.tts

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.Locale
import kotlin.coroutines.resume

/**
 * Wraps Android TextToSpeech to speak English text.
 * Uses [suspendCancellableCoroutine] so callers can simply `await` speech completion.
 */
class TextToSpeechService(context: Context) {

    private var tts: TextToSpeech? = null
    private var isReady = false

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts?.apply {
                    language = Locale.US
                    setSpeechRate(0.95f)
                    setPitch(1.0f)
                }
                isReady = true
            }
        }
    }

    /**
     * Speaks [text] aloud and suspends until the utterance finishes.
     * Returns true on success, false on error or TTS not ready.
     */
    suspend fun speak(text: String): Boolean = suspendCancellableCoroutine { cont ->
        val engine = tts
        if (!isReady || engine == null) {
            cont.resume(false)
            return@suspendCancellableCoroutine
        }

        val utteranceId = "VB_${System.currentTimeMillis()}"

        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) = Unit
            override fun onDone(id: String?) {
                if (cont.isActive) cont.resume(true)
            }
            @Deprecated("Deprecated in API 21")
            override fun onError(id: String?) {
                if (cont.isActive) cont.resume(false)
            }
            override fun onError(id: String?, errorCode: Int) {
                if (cont.isActive) cont.resume(false)
            }
        })

        engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)

        cont.invokeOnCancellation { engine.stop() }
    }

    fun stop() { tts?.stop() }

    fun shutdown() {
        tts?.stop()
        tts?.shutdown()
        tts = null
        isReady = false
    }
}

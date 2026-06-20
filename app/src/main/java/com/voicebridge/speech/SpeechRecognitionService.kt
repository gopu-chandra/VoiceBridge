package com.voicebridge.speech

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Wraps Android's built-in [SpeechRecognizer] for Malayalam (ml-IN).
 *
 * No extra Gradle dependency required — uses android.speech SDK classes.
 * Requires the Google app (or Google Speech Services) on the device.
 *
 * Silence detection is handled by the OS:
 *   EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS = 1500 ms
 *
 * [onListeningStarted] fires when the mic opens (→ RECORDING state).
 * [onProcessing]       fires when speech ends and recognition begins (→ RECOGNIZING state).
 */
class SpeechRecognitionService(private val context: Context) {

    var onListeningStarted: (() -> Unit)? = null
    var onProcessing: (() -> Unit)? = null

    /**
     * Starts listening for Malayalam speech, waits for 1.5 s of silence,
     * then returns the top recognised transcript (or null on error).
     *
     * Must be called from a coroutine; dispatches internally to [Dispatchers.Main]
     * because [SpeechRecognizer] requires the main thread.
     */
    suspend fun startRecognition(): String? = withContext(Dispatchers.Main) {
        suspendCancellableCoroutine { cont ->
            val recognizer = SpeechRecognizer.createSpeechRecognizer(context)

            recognizer.setRecognitionListener(object : RecognitionListener {

                override fun onReadyForSpeech(params: Bundle?) {
                    onListeningStarted?.invoke()
                }

                override fun onBeginningOfSpeech() { /* speech started */ }

                override fun onEndOfSpeech() {
                    onProcessing?.invoke()
                }

                override fun onResults(results: Bundle?) {
                    val matches = results
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val transcript = matches
                        ?.firstOrNull()
                        ?.trim()
                        ?.takeIf { it.isNotBlank() }
                    recognizer.destroy()
                    if (cont.isActive) cont.resume(transcript)
                }

                override fun onError(error: Int) {
                    recognizer.destroy()
                    val message = when (error) {
                        SpeechRecognizer.ERROR_AUDIO                -> "Microphone error — check mic access"
                        SpeechRecognizer.ERROR_CLIENT               -> "Speech client error (code 5)"
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission denied"
                        SpeechRecognizer.ERROR_NETWORK              -> "Network error — check internet connection"
                        SpeechRecognizer.ERROR_NETWORK_TIMEOUT      -> "Network timeout — check internet connection"
                        SpeechRecognizer.ERROR_NO_MATCH             -> "No speech matched — try speaking clearly"
                        SpeechRecognizer.ERROR_RECOGNIZER_BUSY      -> "Recognizer busy — please wait and retry"
                        SpeechRecognizer.ERROR_SERVER               -> "Server error — try again"
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT       -> "No speech detected — try again"
                        SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED -> "Malayalam not supported on this device — download the language pack"
                        SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> "Malayalam language unavailable — go to Settings → Voice Input → download Malayalam"
                        else                                        -> "Speech recognition error (code $error)"
                    }
                    if (cont.isActive) cont.resumeWithException(Exception(message))
                }

                // Required no-op callbacks
                override fun onRmsChanged(rmsdB: Float) = Unit
                override fun onBufferReceived(buffer: ByteArray?) = Unit
                override fun onPartialResults(partialResults: Bundle?) = Unit
                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                )
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ml-IN")
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                // 1.5 s of silence = end of thought
                putExtra(
                    RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS,
                    1500L
                )
                putExtra(
                    RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS,
                    1500L
                )
            }

            recognizer.startListening(intent)

            cont.invokeOnCancellation {
                recognizer.stopListening()
                recognizer.destroy()
            }
        }
    }

    fun close() { /* no persistent resources */ }
}

package com.voicebridge.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.viewModelScope
import com.voicebridge.speech.SpeechRecognitionService
import com.voicebridge.translation.TranslationService
import com.voicebridge.tts.TextToSpeechService
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class MainViewModel(application: Application) : AndroidViewModel(application) {

    // ── State machine ────────────────────────────────────────────────────────
    enum class AppState {
        IDLE,
        RECORDING,
        RECOGNIZING,
        TRANSLATING,
        SPEAKING,
        DOWNLOADING_MODEL,
        ERROR
    }

    private val _state          = MutableLiveData(AppState.IDLE)
    val state: LiveData<AppState> = _state

    private val _originalText   = MutableLiveData("")
    val originalText: LiveData<String> = _originalText

    private val _translatedText = MutableLiveData("")
    val translatedText: LiveData<String> = _translatedText

    private val _errorMessage   = MutableLiveData<String?>(null)
    val errorMessage: LiveData<String?> = _errorMessage

    private val _modelReady     = MutableLiveData(false)
    val modelReady: LiveData<Boolean> = _modelReady

    // ── Services ─────────────────────────────────────────────────────────────
    private val speechService = SpeechRecognitionService(application).apply {
        // Bridge SpeechRecognizer callbacks → ViewModel state
        onListeningStarted = { _state.postValue(AppState.RECORDING) }
        onProcessing       = { _state.postValue(AppState.RECOGNIZING) }
    }
    private val translationService = TranslationService()
    private val ttsService         = TextToSpeechService(application)

    private var activeJob: Job? = null

    // ── Public API ────────────────────────────────────────────────────────────

    /** Call once on startup to pre-download the translation model. */
    fun downloadTranslationModel() {
        viewModelScope.launch {
            _state.postValue(AppState.DOWNLOADING_MODEL)
            val ok = translationService.ensureModelReady()
            _modelReady.postValue(ok)
            _state.postValue(AppState.IDLE)
            if (!ok) _errorMessage.postValue(
                "Failed to download translation model. Check your internet connection."
            )
        }
    }

    /** Starts the full pipeline: listen → recognise → translate → speak. */
    fun startListening() {
        if (_state.value == AppState.RECORDING) return
        activeJob?.cancel()
        activeJob = viewModelScope.launch {
            _errorMessage.postValue(null)
            try {
                // 1. Listen — SpeechRecognizer handles mic + silence detection (1.5 s).
                //    State transitions to RECORDING via onListeningStarted callback,
                //    then to RECOGNIZING via onProcessing callback.
                val malayalamText = speechService.startRecognition()

                if (malayalamText.isNullOrBlank()) {
                    _errorMessage.postValue("Could not recognise speech — please try again.")
                    _state.postValue(AppState.ERROR)
                    return@launch
                }
                _originalText.postValue(malayalamText)

                // 2. Translate to English — throws on failure with a descriptive message
                _state.postValue(AppState.TRANSLATING)
                val englishText = translationService.translate(malayalamText)
                _translatedText.postValue(englishText)

                // 3. Speak the translation
                _state.postValue(AppState.SPEAKING)
                ttsService.speak(englishText)

                _state.postValue(AppState.IDLE)

            } catch (e: Exception) {
                _errorMessage.postValue("Error: ${e.localizedMessage}")
                _state.postValue(AppState.ERROR)
            }
        }
    }

    /** Stops active listening or TTS playback. */
    fun stopListening() {
        ttsService.stop()
        activeJob?.cancel()
        _state.postValue(AppState.IDLE)
    }

    fun clearResults() {
        _originalText.postValue("")
        _translatedText.postValue("")
        _errorMessage.postValue(null)
        _state.postValue(AppState.IDLE)
    }

    override fun onCleared() {
        super.onCleared()
        speechService.close()
        translationService.close()
        ttsService.shutdown()
    }
}

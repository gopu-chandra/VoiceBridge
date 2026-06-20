package com.voicebridge

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.View
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.snackbar.Snackbar
import com.voicebridge.databinding.ActivityMainBinding
import com.voicebridge.ui.MainViewModel

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private val viewModel: MainViewModel by viewModels()

    // Permission launcher
    private val requestMicPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) viewModel.startListening()
            else showSnackbar("Microphone permission is required to record audio.")
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setupListeners()
        observeViewModel()

        // Pre-download translation model in background
        viewModel.downloadTranslationModel()
    }

    // ── UI setup ──────────────────────────────────────────────────────────────

    private fun setupListeners() {
        binding.btnMic.setOnClickListener {
            when (viewModel.state.value) {
                MainViewModel.AppState.RECORDING,
                MainViewModel.AppState.SPEAKING -> viewModel.stopListening()
                else -> checkPermissionAndRecord()
            }
        }

        binding.btnClear.setOnClickListener {
            viewModel.clearResults()
        }
    }

    private fun observeViewModel() {
        viewModel.state.observe(this) { state ->
            updateUi(state)
        }

        viewModel.originalText.observe(this) { text ->
            binding.tvOriginal.text = text
            binding.cardOriginal.visibility = if (text.isBlank()) View.GONE else View.VISIBLE
        }

        viewModel.translatedText.observe(this) { text ->
            binding.tvTranslated.text = text
            binding.cardTranslated.visibility = if (text.isBlank()) View.GONE else View.VISIBLE
        }

        viewModel.errorMessage.observe(this) { msg ->
            if (!msg.isNullOrBlank()) showSnackbar(msg)
        }
    }

    private fun updateUi(state: MainViewModel.AppState) {
        binding.apply {
            when (state) {
                MainViewModel.AppState.IDLE -> {
                    statusLabel.text = "Tap the mic to speak in Malayalam"
                    btnMic.setImageResource(R.drawable.ic_mic)
                    btnMic.isEnabled = true
                    progressBar.visibility = View.GONE
                    pulseRing.visibility = View.GONE
                }
                MainViewModel.AppState.RECORDING -> {
                    statusLabel.text = "Listening… speak in Malayalam"
                    btnMic.setImageResource(R.drawable.ic_stop)
                    btnMic.isEnabled = true
                    progressBar.visibility = View.GONE
                    pulseRing.visibility = View.VISIBLE
                }
                MainViewModel.AppState.RECOGNIZING -> {
                    statusLabel.text = "Recognising speech…"
                    btnMic.isEnabled = false
                    progressBar.visibility = View.VISIBLE
                    pulseRing.visibility = View.GONE
                }
                MainViewModel.AppState.TRANSLATING -> {
                    statusLabel.text = "Translating to English…"
                    btnMic.isEnabled = false
                    progressBar.visibility = View.VISIBLE
                    pulseRing.visibility = View.GONE
                }
                MainViewModel.AppState.SPEAKING -> {
                    statusLabel.text = "Speaking translation…"
                    btnMic.setImageResource(R.drawable.ic_stop)
                    btnMic.isEnabled = true
                    progressBar.visibility = View.GONE
                    pulseRing.visibility = View.GONE
                }
                MainViewModel.AppState.DOWNLOADING_MODEL -> {
                    statusLabel.text = "Downloading translation model…"
                    btnMic.isEnabled = false
                    progressBar.visibility = View.VISIBLE
                    pulseRing.visibility = View.GONE
                }
                MainViewModel.AppState.ERROR -> {
                    statusLabel.text = "Something went wrong. Tap mic to retry."
                    btnMic.setImageResource(R.drawable.ic_mic)
                    btnMic.isEnabled = true
                    progressBar.visibility = View.GONE
                    pulseRing.visibility = View.GONE
                }
            }
        }
    }

    // ── Permissions ───────────────────────────────────────────────────────────

    private fun checkPermissionAndRecord() {
        when {
            ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                    == PackageManager.PERMISSION_GRANTED -> viewModel.startListening()

            shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO) -> {
                showSnackbar("Microphone access is needed to record your voice.")
                requestMicPermission.launch(Manifest.permission.RECORD_AUDIO)
            }

            else -> requestMicPermission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    private fun showSnackbar(msg: String) {
        Snackbar.make(binding.root, msg, Snackbar.LENGTH_LONG).show()
    }
}

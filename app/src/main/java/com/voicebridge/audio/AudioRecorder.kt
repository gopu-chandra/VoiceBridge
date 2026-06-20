package com.voicebridge.audio

import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlin.math.abs

/**
 * Records PCM-16bit mono audio from the microphone.
 * Automatically stops after [SILENCE_DURATION_MS] ms of silence following speech.
 */
class AudioRecorder {

    companion object {
        const val SAMPLE_RATE = 16000          // Hz — required by ML Kit Speech
        private const val CHANNEL_CONFIG = AudioFormat.CHANNEL_IN_MONO
        private const val AUDIO_FORMAT   = AudioFormat.ENCODING_PCM_16BIT

        private const val SILENCE_THRESHOLD    = 600   // RMS amplitude threshold
        private const val SILENCE_DURATION_MS  = 1500L // 1.5 s of silence = end of thought
        private const val MIN_SPEECH_MS        = 300L  // ignore clips shorter than this
    }

    @Volatile private var audioRecord: AudioRecord? = null
    @Volatile private var stopRequested = false

    /**
     * Suspends until speech is detected, then records until 1.5 s of silence.
     * Returns raw PCM bytes, or null if no meaningful speech was captured.
     */
    suspend fun recordUntilSilence(): ByteArray? = withContext(Dispatchers.IO) {
        stopRequested = false

        val minBuffer = AudioRecord.getMinBufferSize(SAMPLE_RATE, CHANNEL_CONFIG, AUDIO_FORMAT)
        val record = AudioRecord(
            MediaRecorder.AudioSource.MIC,
            SAMPLE_RATE, CHANNEL_CONFIG, AUDIO_FORMAT,
            minBuffer * 4
        )

        if (record.state != AudioRecord.STATE_INITIALIZED) {
            record.release()
            return@withContext null
        }

        audioRecord = record
        record.startRecording()

        val chunkSamples = SAMPLE_RATE / 10        // 100 ms chunks
        val readBuf      = ShortArray(chunkSamples)
        val audioOut     = mutableListOf<Short>()

        var speechStarted   = false
        var speechStartTime = 0L
        var silenceStart    = 0L

        try {
            while (isActive && !stopRequested) {
                val read = record.read(readBuf, 0, chunkSamples)
                if (read <= 0) continue

                // Append samples
                for (i in 0 until read) audioOut.add(readBuf[i])

                val rms = rms(readBuf, read)
                val now = System.currentTimeMillis()

                if (rms > SILENCE_THRESHOLD) {
                    if (!speechStarted) {
                        speechStarted   = true
                        speechStartTime = now
                    }
                    silenceStart = 0L
                } else if (speechStarted) {
                    if (silenceStart == 0L) silenceStart = now
                    else if (now - silenceStart >= SILENCE_DURATION_MS) break
                }
            }
        } finally {
            record.stop()
            record.release()
            audioRecord = null
        }

        if (!speechStarted) return@withContext null
        if (System.currentTimeMillis() - speechStartTime < MIN_SPEECH_MS) return@withContext null

        // Convert Short samples → little-endian PCM bytes
        val bytes = ByteArray(audioOut.size * 2)
        audioOut.forEachIndexed { i, sample ->
            bytes[i * 2]     = (sample.toInt() and 0xFF).toByte()
            bytes[i * 2 + 1] = ((sample.toInt() shr 8) and 0xFF).toByte()
        }
        bytes
    }

    fun stop() {
        stopRequested = true
        audioRecord?.stop()
    }

    private fun rms(buf: ShortArray, count: Int): Double {
        if (count == 0) return 0.0
        var sum = 0.0
        for (i in 0 until count) sum += buf[i].toDouble() * buf[i].toDouble()
        return Math.sqrt(sum / count)
    }
}

package com.voicebridge.translation

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Translates Malayalam → English using the Google Translate public endpoint.
 *
 * No API key or model download required.
 * Requires internet access (INTERNET permission already declared in manifest).
 */
class TranslationService {

    // No offline model — always ready as long as there is internet
    suspend fun ensureModelReady(): Boolean = true

    /**
     * Translates [malayalamText] to English.
     * Throws [Exception] with a descriptive message on failure.
     */
    suspend fun translate(malayalamText: String): String = withContext(Dispatchers.IO) {
        val encoded = URLEncoder.encode(malayalamText, "UTF-8")
        val url = URL(
            "https://translate.googleapis.com/translate_a/single" +
            "?client=gtx&sl=ml&tl=en&dt=t&q=$encoded"
        )

        val connection = url.openConnection() as HttpURLConnection
        connection.requestMethod  = "GET"
        connection.connectTimeout = 10_000
        connection.readTimeout    = 10_000

        try {
            val responseCode = connection.responseCode
            if (responseCode != HttpURLConnection.HTTP_OK) {
                throw Exception("Translation request failed (HTTP $responseCode). Check internet connection.")
            }
            val body = connection.inputStream.bufferedReader().readText()
            parseTranslation(body)
        } finally {
            connection.disconnect()
        }
    }

    /**
     * Parses the Google Translate JSON response.
     * Format: [[["translatedChunk","original",...], ...], null, "ml"]
     */
    private fun parseTranslation(json: String): String {
        val root         = JSONArray(json)
        val translations = root.getJSONArray(0)
        val sb           = StringBuilder()

        for (i in 0 until translations.length()) {
            val chunk = translations.getJSONArray(i)
            if (!chunk.isNull(0)) sb.append(chunk.getString(0))
        }

        val result = sb.toString().trim()
        if (result.isBlank()) throw Exception("Translation returned an empty result.")
        return result
    }

    fun close() { /* no persistent resources */ }
}

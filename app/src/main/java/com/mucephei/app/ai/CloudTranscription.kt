package com.mucephei.app.ai

import android.content.Context
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.coroutineContext

/** Voice transcription by a cloud model. Needs a connection; the audio is sent to the chosen provider. */
object CloudTranscription {

    enum class Engine(val label: String, val provider: RemoteProvider, val defaultModel: String, val note: String) {
        GEMINI("Google Gemini", RemoteProvider.GEMINI, "gemini-2.5-flash", "Handles many languages and mixed speech"),
        MISTRAL("Mistral Voxtral", RemoteProvider.MISTRAL, "voxtral-mini-latest", "A dedicated speech-to-text model"),
        CUSTOM("Custom server", RemoteProvider.CUSTOM, "", "Any server with a /audio/transcriptions endpoint")
    }

    private const val PREFS = "cloud_transcription"
    private const val SAMPLE_RATE = 16_000
    private const val CHUNK_SECONDS = 300

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun enabled(c: Context) = prefs(c).getBoolean("enabled", false)
    fun setEnabled(c: Context, on: Boolean) = prefs(c).edit().putBoolean("enabled", on).apply()

    fun engine(c: Context): Engine =
        Engine.values().firstOrNull { it.name == prefs(c).getString("engine", null) } ?: Engine.GEMINI

    fun setEngine(c: Context, e: Engine) = prefs(c).edit().putString("engine", e.name).apply()

    fun model(c: Context, e: Engine = engine(c)): String =
        prefs(c).getString("model_${e.name}", null)?.takeIf { it.isNotBlank() } ?: e.defaultModel

    fun setModel(c: Context, e: Engine, model: String) = prefs(c).edit().putString("model_${e.name}", model.trim()).apply()

    /** The key (and, for a custom server, the address) is the one saved for that provider under Remote AI. */
    private fun connection(c: Context, e: Engine) = RemoteAi.loadFor(c, e.provider)

    /** Why cloud transcription can't be used right now, or null when it is ready. */
    fun problem(c: Context): String? {
        if (!enabled(c)) return "Cloud transcription is off."
        val e = engine(c)
        val cfg = connection(c, e)
        if (e != Engine.CUSTOM && cfg.apiKey.isBlank()) return "Add your ${e.provider.label} API key in Settings > AI model > Remote AI."
        if (e == Engine.CUSTOM && !cfg.baseUrl.startsWith("http")) return "Set the custom server address in Settings > AI model > Remote AI."
        val m = model(c, e)
        if (m.isBlank()) return "Enter a model name for the custom server."
        if (m.lowercase().let { it.contains("whisper") || RemoteAi.isBlockedModel(it) }) {
            return "Models made by OpenAI (including Whisper) are not available in MuCephei. Choose another model."
        }
        return null
    }

    /** Transcribes 16 kHz mono [samples]. Long recordings are sent in 5-minute pieces. Throws a readable message on failure. */
    suspend fun transcribe(context: Context, samples: FloatArray, onProgress: (Int, Int) -> Unit = { _, _ -> }): String =
        withContext(Dispatchers.IO) {
            problem(context)?.let { throw IllegalStateException(it) }
            if (samples.isEmpty()) throw IllegalStateException("There is no audio to transcribe.")
            val e = engine(context)
            val cfg = connection(context, e)
            val model = model(context, e)
            val step = SAMPLE_RATE * CHUNK_SECONDS
            val pieces = (samples.size + step - 1) / step
            val out = StringBuilder()
            for (i in 0 until pieces) {
                coroutineContext.ensureActive()
                onProgress(i, pieces)
                val wav = wav(samples, i * step, minOf(samples.size, (i + 1) * step))
                val text = when (e) {
                    Engine.GEMINI -> viaGemini(cfg, model, wav)
                    else -> viaTranscriptionsEndpoint(cfg, model, wav)
                }
                if (text.isNotBlank()) {
                    if (out.isNotEmpty()) out.append(' ')
                    out.append(text.trim())
                }
            }
            onProgress(pieces, pieces)
            out.toString().trim()
        }

    private fun wav(s: FloatArray, from: Int, to: Int): ByteArray {
        val n = to - from
        val dataLen = n * 2
        val b = ByteArray(44 + dataLen)
        fun i32(o: Int, v: Int) { b[o] = v.toByte(); b[o + 1] = (v shr 8).toByte(); b[o + 2] = (v shr 16).toByte(); b[o + 3] = (v shr 24).toByte() }
        fun i16(o: Int, v: Int) { b[o] = v.toByte(); b[o + 1] = (v shr 8).toByte() }
        "RIFF".toByteArray().copyInto(b, 0); i32(4, 36 + dataLen)
        "WAVEfmt ".toByteArray().copyInto(b, 8); i32(16, 16); i16(20, 1); i16(22, 1)
        i32(24, SAMPLE_RATE); i32(28, SAMPLE_RATE * 2); i16(32, 2); i16(34, 16)
        "data".toByteArray().copyInto(b, 36); i32(40, dataLen)
        for (k in 0 until n) i16(44 + 2 * k, (s[from + k].coerceIn(-1f, 1f) * 32767f).toInt())
        return b
    }

    private fun fail(code: Int, raw: String): Nothing {
        val msg = runCatching {
            val j = JSONObject(raw)
            j.optJSONObject("error")?.optString("message")?.takeIf { it.isNotBlank() } ?: j.optString("message")
        }.getOrNull().orEmpty()
        val hint = when (code) {
            401, 403 -> "The API key was not accepted."
            404 -> "Model or address not found."
            413 -> "The recording is too large for this provider."
            429 -> "Rate limit or quota reached."
            else -> ""
        }
        throw RuntimeException(listOf("HTTP $code", hint, msg.take(200)).filter { it.isNotBlank() }.joinToString(" \u2013 "))
    }

    private fun viaGemini(cfg: RemoteAiConfig, model: String, wav: ByteArray): String {
        val body = JSONObject().put(
            "contents",
            JSONArray().put(
                JSONObject().put(
                    "parts",
                    JSONArray()
                        .put(JSONObject().put("text", "Transcribe this audio exactly as spoken, in its original language. Output only the transcript, with no comments."))
                        .put(JSONObject().put("inline_data", JSONObject().put("mime_type", "audio/wav").put("data", Base64.encodeToString(wav, Base64.NO_WRAP))))
                )
            )
        ).toString()
        val conn = (URL("${cfg.baseUrl.trimEnd('/')}/models/$model:generateContent").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"; connectTimeout = 20_000; readTimeout = 180_000; doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("x-goog-api-key", cfg.apiKey)
        }
        try {
            conn.outputStream.use { it.write(body.toByteArray()) }
            val code = conn.responseCode
            if (code !in 200..299) fail(code, conn.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty())
            val parts = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
                .optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")
            return buildString { if (parts != null) for (i in 0 until parts.length()) append(parts.optJSONObject(i)?.optString("text").orEmpty()) }
        } finally {
            conn.disconnect()
        }
    }

    private fun viaTranscriptionsEndpoint(cfg: RemoteAiConfig, model: String, wav: ByteArray): String {
        val boundary = "----mucephei${System.currentTimeMillis()}"
        val body = ByteArrayOutputStream().apply {
            fun text(s: String) = write(s.toByteArray(Charsets.UTF_8))
            text("--$boundary\r\nContent-Disposition: form-data; name=\"model\"\r\n\r\n$model\r\n")
            text("--$boundary\r\nContent-Disposition: form-data; name=\"file\"; filename=\"audio.wav\"\r\nContent-Type: audio/wav\r\n\r\n")
            write(wav)
            text("\r\n--$boundary--\r\n")
        }.toByteArray()
        val conn = (URL("${cfg.baseUrl.trimEnd('/')}/audio/transcriptions").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"; connectTimeout = 20_000; readTimeout = 180_000; doOutput = true
            setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
            if (cfg.apiKey.isNotBlank()) setRequestProperty("Authorization", "Bearer ${cfg.apiKey}")
        }
        try {
            conn.outputStream.use { it.write(body) }
            val code = conn.responseCode
            if (code !in 200..299) fail(code, conn.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty())
            return JSONObject(conn.inputStream.bufferedReader().use { it.readText() }).optString("text")
        } finally {
            conn.disconnect()
        }
    }
}

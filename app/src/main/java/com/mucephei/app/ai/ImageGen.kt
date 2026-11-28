package com.mucephei.app.ai

import android.content.Context
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Text-to-image through the remote provider already configured under Remote AI (same key, same address).
 * Gemini and xAI (and custom servers with an image endpoint) can draw; the on-device text models cannot.
 */
object ImageGen {
    private const val PREFS = "image_gen"

    fun supports(provider: RemoteProvider): Boolean = when (provider) {
        RemoteProvider.GEMINI, RemoteProvider.XAI, RemoteProvider.CUSTOM -> true
        else -> false
    }

    fun defaultModel(provider: RemoteProvider): String = when (provider) {
        RemoteProvider.GEMINI -> "gemini-2.5-flash-image"
        RemoteProvider.XAI -> "grok-2-image"
        else -> ""
    }

    fun model(context: Context, provider: RemoteProvider): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString("model_${provider.name}", null)?.takeIf { it.isNotBlank() } ?: defaultModel(provider)

    fun setModel(context: Context, provider: RemoteProvider, model: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("model_${provider.name}", model.trim()).apply()
    }

    /** Draws [prompt] and returns the image file (in the cache; attach it to a note to keep it). */
    suspend fun generate(context: Context, config: RemoteAiConfig, model: String, prompt: String): Result<File> =
        withContext(Dispatchers.IO) {
            // Checked on the device, before any request body is built: a blocked prompt never reaches a model.
            if (com.mucephei.app.safety.ImagePromptGuard.check(prompt).blocked) {
                return@withContext Result.failure(com.mucephei.app.safety.ImagePromptGuard.BlockedException())
            }
            try {
                val base = config.baseUrl.trimEnd('/')
                val bytes: ByteArray
                var ext = "png"
                if (config.provider.protocol == RemoteProtocol.GEMINI) {
                    val body = JSONObject()
                        .put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", prompt)))))
                        .put("generationConfig", JSONObject().put("responseModalities", JSONArray().put("TEXT").put("IMAGE")))
                    val json = post("$base/models/$model:generateContent", body.toString(), mapOf("x-goog-api-key" to config.apiKey))
                    val parts = json.optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")
                    var data: String? = null
                    if (parts != null) for (i in 0 until parts.length()) {
                        val inline = parts.optJSONObject(i)?.let { it.optJSONObject("inlineData") ?: it.optJSONObject("inline_data") }
                        if (inline != null) {
                            data = inline.optString("data")
                            if (inline.optString("mimeType", inline.optString("mime_type")).contains("jpeg")) ext = "jpg"
                            break
                        }
                    }
                    if (data.isNullOrBlank()) return@withContext Result.failure(Exception("The model did not return an image. Try rewording the prompt."))
                    bytes = Base64.decode(data, Base64.DEFAULT)
                } else {
                    val body = JSONObject().put("model", model).put("prompt", prompt).put("n", 1)
                    // Ask for the picture itself rather than a link that may expire.
                    body.put("response_format", "b64_json")
                    val headers = if (config.apiKey.isNotBlank()) mapOf("Authorization" to "Bearer ${config.apiKey}") else emptyMap()
                    val json = post("$base/images/generations", body.toString(), headers)
                    val item = json.optJSONArray("data")?.optJSONObject(0)
                    val b64 = item?.optString("b64_json").orEmpty()
                    val url = item?.optString("url").orEmpty()
                    bytes = when {
                        b64.isNotBlank() -> Base64.decode(b64, Base64.DEFAULT)
                        url.startsWith("http") -> URL(url).openStream().use { it.readBytes() }
                        else -> return@withContext Result.failure(Exception("The provider returned no image."))
                    }
                }
                val dir = File(context.cacheDir, "generated").apply { mkdirs() }
                val file = File(dir, "generated_${System.currentTimeMillis()}.$ext")
                file.writeBytes(bytes)
                Result.success(file)
            } catch (e: Exception) {
                Result.failure(Exception(e.localizedMessage ?: "Image generation failed."))
            }
        }

    private fun post(url: String, body: String, headers: Map<String, String>): JSONObject {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 20_000
            readTimeout = 150_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
        }
        try {
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            if (code !in 200..299) {
                val raw = conn.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                val msg = runCatching { JSONObject(raw).optJSONObject("error")?.optString("message") }.getOrNull()
                val hint = when (code) {
                    400 -> "The request was rejected (check the image model name or the prompt)."
                    401, 403 -> "The API key was not accepted or has no image access."
                    404 -> "Image model or address not found."
                    429 -> "Rate limit or quota reached."
                    else -> ""
                }
                throw RuntimeException(listOf("HTTP $code", hint, msg?.take(200)).filter { !it.isNullOrBlank() }.joinToString(" \u2013 "))
            }
            return JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
        } finally {
            conn.disconnect()
        }
    }
}

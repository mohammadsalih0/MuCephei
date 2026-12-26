package com.mucephei.app.ai

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** How a provider's HTTP API is spoken. */
enum class RemoteProtocol { CHAT_COMPAT, ANTHROPIC, GEMINI }

/** A remote AI provider the user can connect with their own API key. */
enum class RemoteProvider(
    val label: String,
    val protocol: RemoteProtocol,
    val defaultBaseUrl: String,
    val defaultModel: String,
    val keyHint: String
) {
    ANTHROPIC("Anthropic", RemoteProtocol.ANTHROPIC, "https://api.anthropic.com/v1", "claude-sonnet-5-5", "sk-ant-\u2026"),
    GEMINI("Google Gemini", RemoteProtocol.GEMINI, "https://generativelanguage.googleapis.com/v1beta", "gemini-2.5-flash", "AIza\u2026"),
    MISTRAL("Mistral", RemoteProtocol.CHAT_COMPAT, "https://api.mistral.ai/v1", "mistral-small-latest", "API key"),
    XAI("xAI (Grok)", RemoteProtocol.CHAT_COMPAT, "https://api.x.ai/v1", "grok-3-mini", "xai-\u2026"),
    DEEPSEEK("DeepSeek", RemoteProtocol.CHAT_COMPAT, "https://api.deepseek.com", "deepseek-chat", "sk-\u2026"),
    GROQ("Groq", RemoteProtocol.CHAT_COMPAT, "https://api.groq.com/openai/v1", "llama-3.3-70b-versatile", "gsk_\u2026"),
    OPENROUTER("OpenRouter", RemoteProtocol.CHAT_COMPAT, "https://openrouter.ai/api/v1", "meta-llama/llama-3.3-70b-instruct", "sk-or-\u2026"),
    PERPLEXITY("Perplexity", RemoteProtocol.CHAT_COMPAT, "https://api.perplexity.ai", "sonar", "pplx-\u2026"),
    CUSTOM("Custom (compatible API)", RemoteProtocol.CHAT_COMPAT, "https://", "", "API key (optional)");

    companion object {
        /** Providers that used to exist; their saved settings and keys are removed on startup. */
        val REMOVED = listOf("OPENAI")

        fun fromName(name: String?): RemoteProvider = values().firstOrNull { it.name == name } ?: ANTHROPIC
    }
}

data class RemoteAiConfig(
    val enabled: Boolean,
    val provider: RemoteProvider,
    val model: String,
    val baseUrl: String,
    val apiKey: String
) {
    val ready: Boolean
        get() = enabled && model.isNotBlank() && baseUrl.startsWith("http") &&
            (apiKey.isNotBlank() || provider == RemoteProvider.CUSTOM)
}

/** Stores the API key encrypted with a hardware-backed Android Keystore key (AES-GCM). */
private object KeyVault {
    private const val ALIAS = "mucephei_remote_ai_key"

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return gen.generateKey()
    }

    fun encrypt(plain: String): String {
        if (plain.isEmpty()) return ""
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key())
        val out = c.doFinal(plain.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(c.iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(out, Base64.NO_WRAP)
    }

    fun decrypt(stored: String): String {
        if (stored.isEmpty()) return ""
        return try {
            val (ivB64, dataB64) = stored.split(":", limit = 2)
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, Base64.decode(ivB64, Base64.NO_WRAP)))
            String(c.doFinal(Base64.decode(dataB64, Base64.NO_WRAP)), Charsets.UTF_8)
        } catch (e: Exception) {
            ""
        }
    }
}

object RemoteAi {
    private const val PREFS = "remote_ai"

    /** Models made by OpenAI are not offered or used, whatever the provider (OpenRouter included). */
    fun isBlockedModel(model: String): Boolean {
        val m = model.trim().lowercase()
        return m.startsWith("openai/") || m.startsWith("gpt-") || m.startsWith("o1") || m.startsWith("o3") || m.startsWith("o4") || m.contains("chatgpt")
    }

    /** Removes everything saved for providers that no longer exist, and switches off remote AI if one was selected. */
    private fun dropRemovedProviders(context: Context) {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val ed = p.edit()
        var changed = false
        for (name in RemoteProvider.REMOVED) {
            for (k in listOf("key_", "model_", "base_")) if (p.contains(k + name)) { ed.remove(k + name); changed = true }
            if (p.getString("provider", null) == name) { ed.putString("provider", RemoteProvider.ANTHROPIC.name).putBoolean("enabled", false); changed = true }
        }
        val orModel = p.getString("model_OPENROUTER", null)
        if (orModel != null && isBlockedModel(orModel)) { ed.remove("model_OPENROUTER"); changed = true }
        if (changed) ed.commit()
    }

    fun load(context: Context): RemoteAiConfig {
        dropRemovedProviders(context)
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val provider = RemoteProvider.fromName(p.getString("provider", null))
        return RemoteAiConfig(
            enabled = p.getBoolean("enabled", false),
            provider = provider,
            model = p.getString("model_${provider.name}", provider.defaultModel) ?: provider.defaultModel,
            baseUrl = p.getString("base_${provider.name}", provider.defaultBaseUrl) ?: provider.defaultBaseUrl,
            apiKey = KeyVault.decrypt(p.getString("key_${provider.name}", "") ?: "")
        )
    }

    /** What is stored for [provider], so the settings form can switch between providers. */
    fun loadFor(context: Context, provider: RemoteProvider): RemoteAiConfig {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return RemoteAiConfig(
            enabled = p.getBoolean("enabled", false),
            provider = provider,
            model = p.getString("model_${provider.name}", provider.defaultModel) ?: provider.defaultModel,
            baseUrl = p.getString("base_${provider.name}", provider.defaultBaseUrl) ?: provider.defaultBaseUrl,
            apiKey = KeyVault.decrypt(p.getString("key_${provider.name}", "") ?: "")
        )
    }

    fun save(context: Context, config: RemoteAiConfig) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean("enabled", config.enabled)
            .putString("provider", config.provider.name)
            .putString("model_${config.provider.name}", config.model.trim())
            .putString("base_${config.provider.name}", config.baseUrl.trim().trimEnd('/'))
            .putString("key_${config.provider.name}", KeyVault.encrypt(config.apiKey.trim()))
            .apply()
        apply(context)
    }

    /** Puts the remote engine in (or takes it out of) [ModelManager] to match the saved settings. */
    fun apply(context: Context) {
        val cfg = load(context)
        ModelManager.remoteEngine = if (cfg.ready) RemoteLLMEngine(cfg) else null
    }

    /** Every saved API key in plain text (provider name -> key), for the locked backup vault. */
    fun exportKeys(context: Context): Map<String, String> =
        RemoteProvider.values().mapNotNull { p ->
            loadFor(context, p).apiKey.takeIf { it.isNotBlank() }?.let { p.name to it }
        }.toMap()

    /** Stores one provider's key without touching which provider is active. */
    fun restoreKey(context: Context, providerName: String, key: String) {
        val provider = RemoteProvider.values().firstOrNull { it.name == providerName } ?: return
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("key_${provider.name}", KeyVault.encrypt(key.trim()))
            .commit()
    }

    /** A short label for the AI source currently in use. */
    fun sourceLabel(context: Context): String {
        val cfg = load(context)
        return if (cfg.ready) "${cfg.provider.label} \u00B7 ${cfg.model}" else "On-device model"
    }

    /** Providers whose model list can be read without an API key (OpenRouter's is public; custom servers usually are). */
    fun listNeedsKey(provider: RemoteProvider): Boolean =
        provider != RemoteProvider.OPENROUTER && provider != RemoteProvider.CUSTOM

    /**
     * Asks the provider which models this key can use. Returns the model ids, or a readable problem.
     * OpenRouter and custom servers answer without a key; the others need one.
     */
    suspend fun listModels(config: RemoteAiConfig): Result<List<String>> = withContext(Dispatchers.IO) {
        try {
            val base = config.baseUrl.trimEnd('/')
            val url = when (config.provider.protocol) {
                RemoteProtocol.CHAT_COMPAT -> "$base/models"
                RemoteProtocol.ANTHROPIC -> "$base/models?limit=100"
                RemoteProtocol.GEMINI -> "$base/models?pageSize=200"
            }
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15_000
                readTimeout = 20_000
                setRequestProperty("Accept", "application/json")
                when (config.provider.protocol) {
                    RemoteProtocol.CHAT_COMPAT ->
                        if (config.apiKey.isNotBlank()) setRequestProperty("Authorization", "Bearer ${config.apiKey}")
                    RemoteProtocol.ANTHROPIC -> {
                        setRequestProperty("x-api-key", config.apiKey)
                        setRequestProperty("anthropic-version", "2023-06-01")
                    }
                    RemoteProtocol.GEMINI -> setRequestProperty("x-goog-api-key", config.apiKey)
                }
            }
            try {
                val code = conn.responseCode
                if (code !in 200..299) {
                    val err = conn.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                    val hint = when (code) {
                        401, 403 -> "The API key was not accepted."
                        404 -> "No model list at this address."
                        else -> "HTTP $code"
                    }
                    return@withContext Result.failure(Exception(hint + (runCatching { JSONObject(err).optJSONObject("error")?.optString("message") }.getOrNull()?.takeIf { !it.isNullOrBlank() }?.let { " \u2013 ${it.take(160)}" } ?: "")))
                }
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                val json = JSONObject(body)
                val ids = ArrayList<String>()
                when (config.provider.protocol) {
                    RemoteProtocol.GEMINI -> {
                        val arr = json.optJSONArray("models") ?: JSONArray()
                        for (i in 0 until arr.length()) {
                            val m = arr.optJSONObject(i) ?: continue
                            val methods = m.optJSONArray("supportedGenerationMethods")
                            var canChat = methods == null
                            if (methods != null) for (k in 0 until methods.length()) if (methods.optString(k) == "generateContent") canChat = true
                            if (canChat) ids.add(m.optString("name").removePrefix("models/"))
                        }
                    }
                    else -> {
                        val arr = json.optJSONArray("data") ?: json.optJSONArray("models") ?: JSONArray()
                        for (i in 0 until arr.length()) {
                            val m = arr.optJSONObject(i)
                            val id = m?.optString("id")?.takeIf { it.isNotBlank() } ?: arr.optString(i)
                            if (id.isNotBlank()) ids.add(id)
                        }
                    }
                }
                val skip = listOf("embed", "tts", "whisper", "dall", "moderation", "audio", "realtime", "transcribe", "image", "rerank", "guard")
                val cleaned = ids.filter { id -> !isBlockedModel(id) && skip.none { id.contains(it, ignoreCase = true) } }
                    .distinct().sorted()
                if (cleaned.isEmpty()) Result.failure(Exception("The provider returned no models.")) else Result.success(cleaned)
            } finally {
                conn.disconnect()
            }
        } catch (e: Exception) {
            Result.failure(Exception(e.localizedMessage ?: "Could not reach the provider."))
        }
    }

    /** Sends a tiny prompt to check the key, model and address. Returns null on success or the problem. */
    suspend fun test(config: RemoteAiConfig): String? {
        val engine = RemoteLLMEngine(config)
        return try {
            val reply = engine.generateAwait("Reply with the single word: OK", idleTimeoutMs = 30_000L)
            if (reply.startsWith("Error")) reply.removePrefix("Error:").trim() else null
        } catch (e: Exception) {
            e.localizedMessage ?: "Could not reach the provider."
        }
    }
}

/**
 * Talks to a remote provider over HTTPS and streams the answer back through the same callback the
 * on-device engines use. Suspends until the answer is complete; failures arrive as "Error: ..." with done = true.
 */
class RemoteLLMEngine(private val config: RemoteAiConfig) : LLMEngine {
    val providerName: String get() = config.provider.label
    val label: String get() = "${config.provider.label} \u00B7 ${config.model}"

    @Volatile
    private var connection: HttpURLConnection? = null

    override suspend fun loadModel(modelFile: File) = Unit

    override fun unloadModel() {
        try {
            connection?.disconnect()
        } catch (_: Exception) {
        }
        connection = null
    }

    override suspend fun generateResponse(prompt: String, onTokenGenerated: (String, Boolean) -> Unit) {
        val cleaned = prompt.trimEnd().removeSuffix("Assistant:").trimEnd()
        try {
            withContext(Dispatchers.IO) { stream(cleaned, onTokenGenerated) }
            onTokenGenerated("", true)
        } catch (e: kotlinx.coroutines.CancellationException) {
            unloadModel()
            throw e
        } catch (e: Exception) {
            onTokenGenerated("Error: ${e.localizedMessage ?: "request failed"}", true)
        }
    }

    private suspend fun stream(prompt: String, emit: (String, Boolean) -> Unit) {
        if (RemoteAi.isBlockedModel(config.model)) {
            throw RuntimeException("Models made by OpenAI are not available in MuCephei. Choose a different model.")
        }
        val base = config.baseUrl.trimEnd('/')
        val (url, body, headers) = when (config.provider.protocol) {
            RemoteProtocol.CHAT_COMPAT -> Triple(
                "$base/chat/completions",
                JSONObject()
                    .put("model", config.model)
                    .put("stream", true)
                    .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", prompt)))
                    .also { body ->
                        if (config.provider == RemoteProvider.OPENROUTER) {
                            // Stated explicitly in the request: route to any model EXCEPT those made by OpenAI.
                            // (OpenRouter's routing field skips these providers; the model name is also checked above.)
                            body.put(
                                "provider",
                                JSONObject()
                                    .put("ignore", JSONArray().put("OpenAI").put("Azure"))
                                    .put("allow_fallbacks", true)
                            )
                        }
                    }
                    .toString(),
                buildMap {
                    if (config.apiKey.isNotBlank()) put("Authorization", "Bearer ${config.apiKey}")
                }
            )
            RemoteProtocol.ANTHROPIC -> Triple(
                "$base/messages",
                JSONObject()
                    .put("model", config.model)
                    .put("max_tokens", 2048)
                    .put("stream", true)
                    .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", prompt)))
                    .toString(),
                mapOf("x-api-key" to config.apiKey, "anthropic-version" to "2023-06-01")
            )
            RemoteProtocol.GEMINI -> Triple(
                "$base/models/${config.model}:streamGenerateContent?alt=sse",
                JSONObject()
                    .put(
                        "contents",
                        JSONArray().put(
                            JSONObject().put("role", "user")
                                .put("parts", JSONArray().put(JSONObject().put("text", prompt)))
                        )
                    ).toString(),
                mapOf("x-goog-api-key" to config.apiKey)
            )
        }

        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 20_000
            readTimeout = 90_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Accept", "text/event-stream")
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
        }
        connection = conn
        try {
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            if (code !in 200..299) {
                val err = conn.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                throw RuntimeException(describeError(code, err))
            }
            BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { reader ->
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val line = reader.readLine() ?: break
                    if (!line.startsWith("data:")) continue
                    val data = line.removePrefix("data:").trim()
                    if (data.isEmpty() || data == "[DONE]") continue
                    val json = try { JSONObject(data) } catch (_: Exception) { continue }
                    when (config.provider.protocol) {
                        RemoteProtocol.CHAT_COMPAT -> {
                            json.optJSONObject("error")?.let { throw RuntimeException(it.optString("message", "provider error")) }
                            val delta = json.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("delta")
                            val piece = delta?.optString("content", "").orEmpty()
                            if (piece.isNotEmpty() && piece != "null") emit(piece, false)
                        }
                        RemoteProtocol.ANTHROPIC -> {
                            when (json.optString("type")) {
                                "content_block_delta" -> {
                                    val piece = json.optJSONObject("delta")?.optString("text", "").orEmpty()
                                    if (piece.isNotEmpty()) emit(piece, false)
                                }
                                "error" -> throw RuntimeException(json.optJSONObject("error")?.optString("message") ?: "provider error")
                                "message_stop" -> return
                            }
                        }
                        RemoteProtocol.GEMINI -> {
                            json.optJSONObject("error")?.let { throw RuntimeException(it.optString("message", "provider error")) }
                            val parts = json.optJSONArray("candidates")?.optJSONObject(0)
                                ?.optJSONObject("content")?.optJSONArray("parts")
                            if (parts != null) {
                                for (i in 0 until parts.length()) {
                                    val piece = parts.optJSONObject(i)?.optString("text", "").orEmpty()
                                    if (piece.isNotEmpty()) emit(piece, false)
                                }
                            }
                        }
                    }
                }
            }
        } finally {
            conn.disconnect()
            if (connection === conn) connection = null
        }
    }

    private fun describeError(code: Int, raw: String): String {
        val message = try {
            val j = JSONObject(raw)
            j.optJSONObject("error")?.optString("message")?.takeIf { it.isNotBlank() }
                ?: j.optString("message").takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            null
        }
        val hint = when (code) {
            400 -> "The request was rejected. Check the model name."
            401, 403 -> "The API key was not accepted."
            404 -> "Model or address not found. Check the model name and base URL."
            429 -> "Rate limit or quota reached."
            in 500..599 -> "The provider is having trouble. Try again shortly."
            else -> ""
        }
        return listOf("HTTP $code", hint, message?.take(200)).filter { !it.isNullOrBlank() }.joinToString(" \u2013 ")
    }
}

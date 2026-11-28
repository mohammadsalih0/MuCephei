package com.mucephei.app.ai

import android.content.Context
import android.net.Uri
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File

/** One saved question/answer exchange. */
data class StoredAskMessage(
    val question: String,
    val answer: String,
    val passages: List<AskPassage> = emptyList()
)

private data class StoredAskConversation(
    val updatedAt: Long = System.currentTimeMillis(),
    val messages: List<StoredAskMessage> = emptyList()
)

/**
 * Keeps each Ask AI conversation on disk, keyed by the page it was about, so that visiting the same
 * page again brings the conversation back. Everything lives in one small JSON file; only the
 * [MAX_CONVERSATIONS] most recently used pages are kept.
 */
object AskAiHistoryStore {
    private const val FILE_NAME = "ask_ai_history.json"
    private const val MAX_CONVERSATIONS = 200

    private val gson = Gson()
    private val lock = Any()

    // Own scope (not the sheet's) so a save started as the sheet closes is never cancelled with it.
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val trackingParams = setOf("fbclid", "gclid", "msclkid", "mc_cid", "mc_eid", "igshid", "ref_src")

    /**
     * Identifies "the same page": scheme, "www." prefix, #fragment, trailing slash and tracking
     * parameters are ignored, so small URL differences still load the same conversation.
     * Returns null for anything that isn't a web page (speed dial, about:blank, ...).
     */
    fun keyFor(url: String?): String? {
        if (url.isNullOrBlank()) return null
        return try {
            val uri = Uri.parse(url.trim())
            val scheme = uri.scheme?.lowercase() ?: return null
            if (scheme != "http" && scheme != "https") return null
            val host = uri.host?.lowercase()?.removePrefix("www.") ?: return null
            val path = (uri.encodedPath ?: "").trimEnd('/')
            val query = uri.queryParameterNames
                .filterNot { it.startsWith("utm_", ignoreCase = true) || it.lowercase() in trackingParams }
                .sorted()
                .flatMap { name -> uri.getQueryParameters(name).map { value -> "$name=$value" } }
                .joinToString("&")
            buildString {
                append(host)
                if (uri.port != -1) append(':').append(uri.port)
                append(path)
                if (query.isNotEmpty()) append('?').append(query)
            }
        } catch (e: Exception) {
            null
        }
    }

    fun load(context: Context, key: String): List<StoredAskMessage> = synchronized(lock) {
        readAll(context)[key]?.messages.orEmpty()
    }

    /** Saves [messages] for [key] without blocking the caller; an empty list forgets the page. */
    fun saveAsync(context: Context, key: String, messages: List<StoredAskMessage>) {
        val appContext = context.applicationContext
        ioScope.launch { save(appContext, key, messages) }
    }

    fun clear(context: Context, key: String) = saveAsync(context, key, emptyList())

    private fun save(context: Context, key: String, messages: List<StoredAskMessage>) = synchronized(lock) {
        val all = readAll(context)
        if (messages.isEmpty()) {
            if (all.remove(key) == null) return@synchronized
        } else {
            all.remove(key) // re-insert so the map stays ordered by last use
            all[key] = StoredAskConversation(System.currentTimeMillis(), messages)
        }
        while (all.size > MAX_CONVERSATIONS) {
            val oldest = all.entries.minByOrNull { it.value.updatedAt }?.key ?: break
            all.remove(oldest)
        }
        writeAll(context, all)
    }

    private fun file(context: Context) = File(context.filesDir, FILE_NAME)

    private fun readAll(context: Context): LinkedHashMap<String, StoredAskConversation> {
        val f = file(context)
        if (!f.exists()) return LinkedHashMap()
        return try {
            val type = object : TypeToken<LinkedHashMap<String, StoredAskConversation>>() {}.type
            gson.fromJson<LinkedHashMap<String, StoredAskConversation>>(f.readText(), type) ?: LinkedHashMap()
        } catch (e: Exception) {
            e.printStackTrace()
            LinkedHashMap()
        }
    }

    private fun writeAll(context: Context, all: Map<String, StoredAskConversation>) {
        try {
            // Write to a temp file first so a crash mid-write can't corrupt the saved history.
            val target = file(context)
            val tmp = File(target.parentFile, "$FILE_NAME.tmp")
            tmp.writeText(gson.toJson(all))
            if (!tmp.renameTo(target)) {
                target.writeText(tmp.readText())
                tmp.delete()
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
}

package com.mucephei.app.ai

import android.content.Context
import com.mucephei.app.MuCepheiApplication
import com.mucephei.app.data.model.Note
import com.mucephei.app.util.stripInlineImageTokens
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.math.abs

/** How strongly the user's interest tags shape what the AI says. */
enum class ToneLevel(val label: String, val hint: String) {
    SOFT("Soft", "Uses your interests only when really needed"),
    ACCEPTABLE("Acceptable", "Brings them up when they relate to the conversation"),
    LEANED("Leaned", "Tunes everything to them and looks for connections")
}

/** The settings behind "interest tags" and tag-aware conversation. Global: every AI feature reads them. */
object AiPersonalization {
    private const val PREFS = "ai_personalization"

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun autoTagEnabled(c: Context) = prefs(c).getBoolean("auto_tag", false)
    fun setAutoTag(c: Context, on: Boolean) = prefs(c).edit().putBoolean("auto_tag", on).apply()

    fun toneEnabled(c: Context) = prefs(c).getBoolean("tone", false)
    fun setTone(c: Context, on: Boolean) = prefs(c).edit().putBoolean("tone", on).apply()

    fun toneLevel(c: Context): ToneLevel =
        ToneLevel.values().firstOrNull { it.name == prefs(c).getString("tone_level", null) } ?: ToneLevel.ACCEPTABLE

    fun setToneLevel(c: Context, level: ToneLevel) = prefs(c).edit().putString("tone_level", level.name).apply()

    /** The instruction that tells the model about the user's interests, or "" when the feature is off or there are no tags. */
    fun toneBlock(c: Context): String {
        if (!toneEnabled(c)) return ""
        val interests = InterestTagStore.topInterests(c, 8)
        if (interests.isEmpty()) return ""
        val list = interests.joinToString("; ")
        return when (toneLevel(c)) {
            ToneLevel.SOFT ->
                "Background about the user: they tend to be interested in: $list. Use this ONLY if it is truly needed " +
                    "to give a good answer; otherwise ignore it completely. Never mention that you have this information."
            ToneLevel.ACCEPTABLE ->
                "About the user: they tend to be interested in: $list. If one of these is clearly related to the current " +
                    "conversation, you may briefly relate your answer to it (an example, an analogy or a pointer). If none " +
                    "is related, ignore the list. Never mention that you have this information."
            ToneLevel.LEANED ->
                "About the user: they tend to be interested in: $list. Talk with these interests in mind: tune your " +
                    "examples, analogies and tone to them as much as you can, and look for real connections between them " +
                    "and the topic being discussed. Answer the question itself first and stay accurate: never invent facts " +
                    "to force a connection. Do not say that you were given a list of interests."
        }
    }

    /** [guideline] (the user's own style prompt) followed by the tone block. Use this wherever a prompt starts. */
    fun withTone(c: Context, guideline: String): String =
        listOf(guideline.trim(), toneBlock(c)).filter { it.isNotBlank() }.joinToString("\n\n")
}

/** The interest tags of every note, kept on this device (a small JSON file in preferences, included in backups). */
object InterestTagStore {
    private const val PREFS = "ai_interest_tags"
    private const val KEY = "entries_v1"

    class Entry(val noteId: String, val tags: List<String>, val textLength: Int, val at: Long)

    private val lock = Any()
    private var cache: LinkedHashMap<String, Entry>? = null

    private fun map(c: Context): LinkedHashMap<String, Entry> {
        cache?.let { return it }
        val m = LinkedHashMap<String, Entry>()
        val raw = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
        if (!raw.isNullOrBlank()) {
            try {
                val o = JSONObject(raw)
                val ids = o.keys()
                while (ids.hasNext()) {
                    val id = ids.next()
                    val e = o.optJSONObject(id) ?: continue
                    val arr = e.optJSONArray("t") ?: continue
                    m[id] = Entry(id, (0 until arr.length()).map { arr.getString(it) }, e.optInt("l"), e.optLong("a"))
                }
            } catch (_: Exception) {
            }
        }
        cache = m
        return m
    }

    private fun persist(c: Context, m: Map<String, Entry>) {
        val o = JSONObject()
        for ((id, e) in m) {
            o.put(id, JSONObject().put("t", JSONArray(e.tags)).put("l", e.textLength).put("a", e.at))
        }
        c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, o.toString()).apply()
    }

    fun get(c: Context, noteId: String): Entry? = synchronized(lock) { map(c)[noteId] }

    fun put(c: Context, noteId: String, tags: List<String>, textLength: Int) = synchronized(lock) {
        val m = map(c)
        m[noteId] = Entry(noteId, tags, textLength, System.currentTimeMillis())
        persist(c, m)
    }

    fun remove(c: Context, noteId: String) = synchronized(lock) {
        val m = map(c)
        if (m.remove(noteId) != null) persist(c, m)
    }

    fun clear(c: Context) = synchronized(lock) {
        val m = map(c)
        m.clear()
        persist(c, m)
    }

    fun count(c: Context): Int = synchronized(lock) { map(c).size }

    /** Every distinct tag with the number of notes it came from, most common first (ties: most recent). */
    fun ranked(c: Context): List<Pair<String, Int>> = synchronized(lock) {
        val counts = HashMap<String, Int>()
        val latest = HashMap<String, Long>()
        for (e in map(c).values) for (t in e.tags) {
            val k = t.lowercase()
            counts[k] = (counts[k] ?: 0) + 1
            latest[k] = maxOf(latest[k] ?: 0L, e.at)
        }
        counts.entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenByDescending { latest[it.key] ?: 0L })
            .map { it.key to it.value }
    }

    fun topInterests(c: Context, limit: Int): List<String> = ranked(c).take(limit).map { it.first }
}

/** Writes interest tags for notes with the configured AI model. */
object InterestTagger {
    private const val MIN_TEXT = 40

    fun textOf(note: Note): String = (note.title + "\n" + stripInlineImageTokens(note.bodyText)).trim()

    /** True when [note] has enough text and was never tagged, or has changed a lot since it was. */
    fun needsTagging(c: Context, note: Note): Boolean {
        if (note.deleted) return false
        val len = textOf(note).length
        if (len < MIN_TEXT) return false
        val old = InterestTagStore.get(c, note.id) ?: return true
        return abs(len - old.textLength) > maxOf(200, old.textLength / 2)
    }

    private val instruction =
        "Read the note below and write 2 to 4 short interest tags. Each tag is a brief phrase (2 to 6 words) that " +
            "says what the writer seems interested in, curious about or working on, for example: learning sourdough " +
            "baking, budget travel in japan, personal finance habits. Describe the person's interest, not the note's " +
            "format. Output one tag per line, lowercase, with no numbering and no other words. If the note shows no " +
            "clear interest, output exactly: none"

    fun parse(raw: String): List<String> =
        raw.replace(Regex("(?s)<think>.*?</think>"), "").lineSequence()
            .map { it.trim().trimStart('-', '*', '\u2022', '#', ' ').replace(Regex("^\\d+[.)]\\s*"), "") }
            .map { it.trim('"', '\'', '\u201C', '\u201D', '.', ',', ';', ' ').lowercase() }
            .filter { it.length in 3..60 && it.split(' ').size <= 8 && it != "none" && !it.endsWith(":") }
            .distinct().take(4).toList()

    /** Tags for one note using [engine]. Throws on a model error. */
    suspend fun tag(engine: LLMEngine, note: Note): List<String> {
        val body = textOf(note).take(3000)
        val reply = engine.generateAwait("$instruction\n\nNote:\n\"\"\"\n$body\n\"\"\"\n\nAssistant:", idleTimeoutMs = 90_000L)
        if (reply.startsWith("Error")) throw NoteAiException(reply)
        return parse(reply)
    }
}

/** Runs [InterestTagger] over existing notes and, in the background, over new and edited ones. */
object InterestAutoTagger {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val pending = HashMap<String, Job>()
    private val engineLock = Mutex()
    private const val DEBOUNCE_MS = 25_000L

    /**
     * Called after a note is saved. Waits until the user stops editing, then tags the note. Automatic runs use the
     * connected cloud model only: an on-device model may be busy with a chat, and two jobs must not share it.
     * (With an on-device model, use "Generate now" in Settings.)
     */
    fun onNoteSaved(context: Context, note: Note) {
        val app = context.applicationContext
        if (!AiPersonalization.autoTagEnabled(app)) return
        synchronized(pending) {
            pending.remove(note.id)?.cancel()
            if (note.deleted) {
                InterestTagStore.remove(app, note.id)
                return
            }
            if (!InterestTagger.needsTagging(app, note)) return
            pending[note.id] = scope.launch {
                delay(DEBOUNCE_MS)
                try {
                    val cfg = RemoteAi.load(app)
                    if (!cfg.ready) return@launch
                    engineLock.withLock {
                        val tags = InterestTagger.tag(RemoteLLMEngine(cfg), note)
                        if (tags.isNotEmpty()) InterestTagStore.put(app, note.id, tags, InterestTagger.textOf(note).length)
                    }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (_: Exception) {
                }
                synchronized(pending) { pending.remove(note.id) }
            }
        }
    }

    data class Result(val tagged: Int, val skipped: Int, val failed: String?)

    /**
     * Tags every note that has no tags yet (or changed a lot). Runs in the foreground from Settings, so it may load
     * the on-device model. [onProgress] gets (done, total).
     */
    suspend fun backfill(context: Context, onProgress: (Int, Int) -> Unit): Result {
        val app = context.applicationContext
        val repo = (app as MuCepheiApplication).repository
        val todo = withContext(Dispatchers.IO) { repo.allNotes.first().filter { InterestTagger.needsTagging(app, it) } }
        if (todo.isEmpty()) return Result(0, 0, null)

        val engine: LLMEngine = engineLock.withLock {
            val cfg = RemoteAi.load(app)
            if (cfg.ready) RemoteLLMEngine(cfg) else loadLocal(app)
        } ?: return Result(0, todo.size, "No AI model is available. Choose a model in Haven or connect a cloud one in Settings > AI model.")

        var done = 0
        var tagged = 0
        var failure: String? = null
        for (note in todo) {
            currentCoroutineContextActive()
            try {
                val tags = InterestTagger.tag(engine, note)
                if (tags.isNotEmpty()) {
                    InterestTagStore.put(app, note.id, tags, InterestTagger.textOf(note).length)
                    tagged++
                } else {
                    // Nothing to learn from this note: remember that, so it is not retried every time.
                    InterestTagStore.put(app, note.id, emptyList(), InterestTagger.textOf(note).length)
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                failure = e.localizedMessage ?: "The model failed."
                break
            }
            done++
            onProgress(done, todo.size)
        }
        return Result(tagged, todo.size - done, failure)
    }

    private suspend fun currentCoroutineContextActive() = kotlin.coroutines.coroutineContext.ensureActive()

    private suspend fun loadLocal(app: Context): LLMEngine? {
        (ModelManager.localEngine as? LLMEngine)?.let { return it }
        val prefs = app.getSharedPreferences("haven_ai_prefs", Context.MODE_PRIVATE)
        withContext(Dispatchers.IO) {
            val path = prefs.getString("model_path", null)
            try {
                ModelOperation(app).loadModel(if (!path.isNullOrBlank()) File(path) else null)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
        return ModelManager.localEngine
    }
    data class Progress(val running: Boolean = false, val done: Int = 0, val total: Int = 0, val message: String = "")

    private val _progress = MutableStateFlow(Progress())
    val progress: StateFlow<Progress> = _progress
    private var backfillJob: Job? = null

    /** Tags every untagged note in the background; survives the Settings dialog closing. */
    fun startBackfill(context: Context) {
        val app = context.applicationContext
        if (backfillJob?.isActive == true) return
        backfillJob = scope.launch {
            _progress.value = Progress(running = true, message = "Starting\u2026")
            val result = try {
                backfill(app) { done, total -> _progress.value = Progress(true, done, total) }
            } catch (e: kotlinx.coroutines.CancellationException) {
                _progress.value = Progress(message = "Stopped")
                throw e
            } catch (e: Exception) {
                Result(0, 0, e.localizedMessage ?: "Failed")
            }
            _progress.value = Progress(
                message = when {
                    result.failed != null -> "Stopped: ${result.failed}"
                    result.tagged == 0 && result.skipped == 0 -> "Every note already has tags."
                    else -> "Done: ${result.tagged} notes tagged."
                }
            )
        }
    }

    fun stopBackfill() { backfillJob?.cancel() }
}

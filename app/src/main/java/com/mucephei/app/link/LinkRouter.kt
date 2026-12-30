package com.mucephei.app.link

import android.content.Context
import android.net.Uri
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.mucephei.app.MuCepheiApplication
import com.mucephei.app.data.model.MediaItem
import com.mucephei.app.data.model.Note
import com.mucephei.app.data.repository.NoteRepository
import com.mucephei.app.util.NoteInbox
import com.mucephei.app.util.inlineImageToken
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import java.util.UUID

/**
 * The whole Link API as MuCephei serves it. A closed list: there is no way to ask for "anything else".
 *
 * What a linked app can NOT do here, by design: read or change notes it did not create, read any note text,
 * delete anything, change settings, read keys or models, browse, run tools, start screens, or touch files.
 */
object LinkRouter {
    private const val MAX_JSON = 192 * 1024

    private val OPS_BY_SCOPE = mapOf(
        "notes.create" to LinkConstants.SCOPE_NOTES_CREATE,
        "notes.append" to LinkConstants.SCOPE_NOTES_APPEND_OWN,
        "notes.anchors.list" to LinkConstants.SCOPE_NOTES_READ_ANCHORS,
        "ai.status" to LinkConstants.SCOPE_AI_ASK,
        "ai.ask" to LinkConstants.SCOPE_AI_ASK
    )

    // A simple per-caller call counter: 30 calls a minute, 6 AI calls a minute.
    private val windows = HashMap<String, ArrayDeque<Long>>()
    private fun allowed(key: String, max: Int): Boolean = synchronized(windows) {
        val now = System.currentTimeMillis()
        val q = windows.getOrPut(key) { ArrayDeque() }
        while (q.isNotEmpty() && now - q.first() > 60_000L) q.removeFirst()
        if (q.size >= max) false else { q.addLast(now); true }
    }

    /** The result of the checks every call must pass: either an error to return, or what the operation needs. */
    private sealed interface Gate {
        class Fail(val reply: JsonObject) : Gate
        class Pass(val id: String?, val args: JsonObject, val caller: String, val grant: LinkGrant?) : Gate
    }

    /**
     * One place for the checks (size, JSON, version, who is calling, scope, rate), so the normal call and the streaming
     * call cannot drift apart. `meta.hello` is the only op that passes without a grant.
     */
    private fun gate(context: Context, callerPkgs: List<String>, op: String, arg: String): Gate {
        var id: String? = null
        if (arg.length > MAX_JSON) return Gate.Fail(err(null, "too_large", "The request is too large."))
        val req = try { JsonParser.parseString(arg.ifBlank { "{}" }).asJsonObject } catch (_: Exception) { return Gate.Fail(err(null, "bad_request", "The request is not valid JSON.")) }
        id = req.str("id")?.take(64)
        val ver = req.get("link")?.takeIf { it.isJsonPrimitive }?.asInt
        if (ver != null && ver != LinkConstants.API) return Gate.Fail(err(id, "unsupported_version", "Only Link API version ${LinkConstants.API} is supported."))
        val args = req.get("args")?.takeIf { it.isJsonObject }?.asJsonObject ?: JsonObject()

        // Which caller? Only a package that is linked and still signed with the same key counts.
        val grant = callerPkgs.firstNotNullOfOrNull { LinkGrants.valid(context, it) }
        val caller = grant?.pkg ?: callerPkgs.firstOrNull() ?: "unknown"
        if (op == "meta.hello") return Gate.Pass(id, args, caller, grant)

        val scope = OPS_BY_SCOPE[op] ?: return Gate.Fail(err(id, "unknown_op", "Unknown operation."))
        if (grant == null) return Gate.Fail(err(id, "needs_user", "Link this app first (MuCephei > Settings > Link an app).", "not_linked"))
        if (scope !in grant.scopes) return Gate.Fail(err(id, "denied", "This app is not allowed to do that.", "scope"))
        if (!allowed("$caller:all", 30) || (op == "ai.ask" && !allowed("$caller:ai", 6))) return Gate.Fail(err(id, "rate_limited", "Too many requests. Try again in a minute."))
        LinkGrants.touch(context, caller)
        return Gate.Pass(id, args, caller, grant)
    }

    fun handle(context: Context, callerPkgs: List<String>, op: String, arg: String): JsonObject {
        val app = context.applicationContext as MuCepheiApplication
        var id: String? = null
        try {
            val g = gate(context, callerPkgs, op, arg)
            if (g is Gate.Fail) return g.reply
            g as Gate.Pass
            id = g.id
            return when (op) {
                "meta.hello" -> ok(id, hello(context, g.grant))
                "notes.create" -> ok(id, createNote(app, g.caller, g.args))
                "notes.append" -> appendOwn(app, g.caller, g.args)?.let { ok(id, it) } ?: err(id, "not_found", "That note does not exist, or was not created by this app.")
                "notes.anchors.list" -> ok(id, listAnchors(app, g.args))
                "ai.status" -> ok(id, aiStatus(context))
                "ai.ask" -> runBlocking { aiAsk(context, id, g.args, null) }
                else -> err(id, "unknown_op", "Unknown operation.")
            }
        } catch (e: BadArg) {
            return err(id, "bad_request", e.message ?: "Bad request.")
        } catch (e: Throwable) {
            return err(id, "failed", "MuCephei could not complete that.")
        }
    }

    /**
     * `ai.ask` with progress. [onPartial] receives the whole answer so far (not just the new piece), possibly many times;
     * the returned JSON is the same final response a plain `ai.ask` gives. Same checks as every other call. Suspends
     * until the answer is complete, so run it in a coroutine (the bound service does).
     */
    suspend fun askStreaming(context: Context, callerPkgs: List<String>, request: String, onPartial: (String) -> Unit): JsonObject {
        var id: String? = null
        try {
            val g = gate(context, callerPkgs, "ai.ask", request)
            if (g is Gate.Fail) return g.reply
            g as Gate.Pass
            id = g.id
            return aiAsk(context, id, g.args, onPartial)
        } catch (e: BadArg) {
            return err(id, "bad_request", e.message ?: "Bad request.")
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Throwable) {
            return err(id, "failed", "MuCephei could not complete that.")
        }
    }

    // ── operations ─────────────────────────────────────────────────────────────

    private fun hello(context: Context, grant: LinkGrant?): JsonObject = JsonObject().apply {
        addProperty("app", LinkConstants.MUCEPHEI_PKG)
        addProperty("version", runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "")
        add("link", JsonArray().apply { add(LinkConstants.API) })
        addProperty("linked", grant != null)
        add("granted", JsonArray().also { a -> grant?.scopes?.sorted()?.forEach { a.add(it) } })
        // What this MuCephei understands beyond the base API (all additive, so "link" stays 1).
        add("features", JsonArray().apply { add(LinkConstants.FEATURE_NOTES_IMAGE) })
        add("ops", JsonArray().also { a -> OPS_BY_SCOPE.filterValues { s -> grant != null && s in grant.scopes }.keys.sorted().forEach { a.add(it) } })
    }

    private fun createNote(app: MuCepheiApplication, caller: String, args: JsonObject): JsonObject {
        val repo = app.repository
        val id = args.str("id")?.takeIf { runCatching { UUID.fromString(it) }.isSuccess } ?: UUID.randomUUID().toString()
        val existing = runBlocking { repo.getNoteById(id) }
        if (existing != null) return JsonObject().apply { addProperty("note_id", id); addProperty("created", false) }

        val title = clean(args.str("title"), 200)
        val text = clean(args.str("text"), 64 * 1024, keepNewlines = true)
        if (title.isEmpty() && text.isEmpty()) throw BadArg("A note needs a title or some text.")
        val tags = (args.get("tags")?.takeIf { it.isJsonArray }?.asJsonArray ?: JsonArray())
            .mapNotNull { e -> e.takeIf { it.isJsonPrimitive }?.asString }
            .map { clean(it, 40).trim('#', ' ') }.filter { it.isNotEmpty() }.distinct().take(10)
        var folder = clean(args.str("folder"), 60).ifEmpty { NoteRepository.OBSERVING_FOLDER }
        // A linked app may not file things into the folders the app itself manages.
        if (folder.equals(NoteRepository.HAVEN_AI_FOLDER, true) || folder.equals(NoteRepository.BRAINSTORM_FOLDER, true)) folder = NoteRepository.OBSERVING_FOLDER

        // An optional picture (see LinkImage). It is read now, during the call, because the sender takes its grant back
        // as soon as this returns. If it cannot be used the note is still created, and the result says so.
        var media: List<MediaItem> = emptyList()
        var body = text
        var imageSaved: Boolean? = null
        var imageReason: String? = null
        val imageUri = args.str("image_uri")
        if (imageUri != null) {
            val alt = clean(args.str("image_alt"), 300).ifEmpty { null }
            when (val r = LinkImage.ingest(app, repo.mediaDirectory, imageUri, args.str("image_mime"), alt, caller)) {
                is LinkImage.Result.Saved -> {
                    media = listOf(r.item)
                    // The picture goes first in the note, as an inline image line (it also shows in the gallery).
                    body = inlineImageToken(r.item.id) + if (text.isNotEmpty()) "\n$text" else ""
                    imageSaved = true
                }
                is LinkImage.Result.Failed -> { imageSaved = false; imageReason = r.reason }
            }
        }

        // Always private: the person decides later whether it syncs. A caller cannot change that.
        val note = Note(id = id, title = title, bodyText = body, media = media, tags = tags.ifEmpty { null }, folder = folder, sourceApp = caller, isPrivate = true)
        try {
            runBlocking { repo.saveNote(note) }
        } catch (e: Throwable) {
            media.forEach { runCatching { java.io.File(it.uri).delete() } }   // do not leave an orphaned picture behind
            throw e
        }
        return JsonObject().apply {
            addProperty("note_id", id); addProperty("created", true)
            addProperty("open", "mucephei://note/$id")
            imageSaved?.let { addProperty("image_saved", it) }
            imageReason?.let { addProperty("image_reason", it) }
        }
    }

    private fun appendOwn(app: MuCepheiApplication, caller: String, args: JsonObject): JsonObject? {
        val noteId = args.str("note_id")?.takeIf { runCatching { UUID.fromString(it) }.isSuccess } ?: throw BadArg("note_id is required.")
        val text = clean(args.str("text"), 16 * 1024, keepNewlines = true)
        if (text.isEmpty()) throw BadArg("text is required.")
        return runBlocking {
            val note = app.repository.getNoteById(noteId)?.takeIf { !it.deleted && it.sourceApp == caller } ?: return@runBlocking null
            NoteInbox.appendTo(app.repository, note.id, text) ?: return@runBlocking null
            JsonObject().apply { addProperty("note_id", note.id) }
        }
    }

    private val ANCHOR = Regex("""\((cosmoscope://sky\?[^)\s]{1,400})\)""")

    private fun listAnchors(app: MuCepheiApplication, args: JsonObject): JsonObject {
        val limit = (args.get("limit")?.takeIf { it.isJsonPrimitive }?.asInt ?: 100).coerceIn(1, 200)
        val notes = runBlocking { app.repository.allNotes.first() }
        val out = JsonArray()
        for (n in notes) {
            if (n.deleted || !n.bodyText.contains("cosmoscope://sky?")) continue
            val anchors = JsonArray()
            var showTitle = false
            for (m in ANCHOR.findAll(n.bodyText).take(8)) {
                val u = Uri.parse(m.groupValues[1])
                val ra = u.getQueryParameter("ra")?.toDoubleOrNull()?.takeIf { it.isFinite() && it in 0.0..360.0 } ?: continue
                val dec = u.getQueryParameter("dec")?.toDoubleOrNull()?.takeIf { it.isFinite() && it in -90.0..90.0 } ?: continue
                val vis = u.getQueryParameter("vis") ?: "pin_only"
                if (vis == "hidden") continue
                if (vis == "title") showTitle = true
                anchors.add(JsonObject().apply {
                    addProperty("name", clean(u.getQueryParameter("name"), 80))
                    addProperty("ra_deg", ra); addProperty("dec_deg", dec)
                    u.getQueryParameter("fov")?.toDoubleOrNull()?.takeIf { it.isFinite() }?.let { addProperty("fov_deg", it.coerceIn(0.01, 160.0)) }
                })
            }
            if (anchors.size() == 0) continue
            out.add(JsonObject().apply {
                addProperty("note_id", n.id)
                addProperty("updated_at", n.updatedAt)
                n.folder?.let { addProperty("folder", it) }
                if (showTitle) addProperty("title", n.title.take(120))
                add("anchors", anchors)
                addProperty("open", "mucephei://note/${n.id}")
            })
            if (out.size() >= limit) break
        }
        return JsonObject().apply { add("notes", out) }
    }

    private fun aiStatus(context: Context): JsonObject {
        val s = HavenGateway.status(context)
        return JsonObject().apply {
            addProperty("available", s.available); addProperty("ready", s.ready)
            addProperty("kind", s.kind); addProperty("label", s.label)
        }
    }

    private suspend fun aiAsk(context: Context, id: String?, args: JsonObject, onPartial: ((String) -> Unit)?): JsonObject {
        val task = args.str("task") ?: "explain"
        if (task !in setOf("explain", "define", "summarize", "ask")) throw BadArg("Unknown task.")
        val facts = clean(args.str("facts"), HavenGateway.MAX_FACTS, keepNewlines = true)
        if (facts.isEmpty()) throw BadArg("facts is required.")
        val question = clean(args.str("question"), HavenGateway.MAX_QUESTION).ifEmpty { null }
        val requireOnDevice = args.get("require_on_device")?.takeIf { it.isJsonPrimitive }?.asBoolean ?: false
        return when (val a = HavenGateway.ask(context, task, facts, question, requireOnDevice, onPartial)) {
            is HavenGateway.Answer.Text -> ok(id, JsonObject().apply {
                addProperty("text", a.text); addProperty("engine", a.kind); addProperty("label", a.label)
            })
            is HavenGateway.Answer.Refused -> err(id, a.code, a.message, a.detail)
        }
    }

    // ── helpers ────────────────────────────────────────────────────────────────

    private class BadArg(message: String) : Exception(message)

    private fun JsonObject.str(k: String): String? = get(k)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString

    /** Strips control characters and caps the length. Callers' text is untrusted. */
    private fun clean(s: String?, max: Int, keepNewlines: Boolean = false): String {
        if (s == null) return ""
        val sb = StringBuilder()
        for (ch in s) {
            if (ch == '\n' && keepNewlines) sb.append(ch)
            else if (ch == '\t') sb.append(' ')
            else if (ch.code >= 0x20 && ch.code != 0x7F) sb.append(ch)
            if (sb.length >= max) break
        }
        return sb.toString().trim()
    }

    fun ok(id: String?, result: JsonObject): JsonObject = JsonObject().apply {
        addProperty("link", LinkConstants.API); id?.let { addProperty("id", it) }
        addProperty("ok", true); add("result", result)
    }

    fun err(id: String?, code: String, message: String, detail: String? = null): JsonObject = JsonObject().apply {
        addProperty("link", LinkConstants.API); id?.let { addProperty("id", it) }
        addProperty("ok", false)
        add("error", JsonObject().apply {
            addProperty("code", code); addProperty("message", message); detail?.let { addProperty("detail", it) }
        })
    }
}

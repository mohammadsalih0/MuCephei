package com.mucephei.app.sync.backup

import android.content.Context
import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.mucephei.app.data.model.ThemePreset
import java.io.File

/**
 * Every SharedPreferences file the app owns, found by looking at the folder rather than from a fixed list, so a
 * preferences file added in a future version is backed up with no change here. Values keep their exact type.
 */
internal object PrefsBackup {
    private val EXCLUDED_PREFIXES = listOf(
        "WebView", "AwOrigin", "com.google", "androidx", "org.chromium", "com.android", "MultiDex", "crash_guard", "backup_state", "Coil"
    )
    private val SECRET_KEY = Regex("(?i)(api[_-]?key|secret|token|passw)")
    private const val THEME_PREFS = "mu_cephei_theme_prefs"

    /** Preference files that belong to the system or the WebView engine, never to the app's own data. */
    fun isExcluded(name: String) = EXCLUDED_PREFIXES.any { name.startsWith(it) }

    fun names(context: Context): List<String> {
        val dir = File(context.applicationInfo.dataDir, "shared_prefs")
        return dir.listFiles { f -> f.isFile && f.name.endsWith(".xml") }
            ?.map { it.name.removeSuffix(".xml") }
            ?.filter { n -> EXCLUDED_PREFIXES.none { n.startsWith(it) } }
            ?.sorted().orEmpty()
    }

    fun moduleOf(name: String): BackupModule = when (name) {
        "mu_cephei_theme_prefs", "app_swipe_settings", "app_hints", "floating_controls" -> BackupModule.SETTINGS
        "note_manual_order", "ai_interest_tags" -> BackupModule.NOTES
        "haven_ai_prefs", "web_search_prefs", "remote_ai", "image_gen", "ai_personalization", "cloud_transcription", "ask_ai_prefs" -> BackupModule.HAVEN
        "oasis_browser_prefs" -> BackupModule.OASIS
        else -> BackupModule.OTHER
    }

    /** Keys whose values are credentials: they go to the locked vault, never into the plain archive. */
    private fun isSecret(name: String, key: String) =
        (name == "remote_ai" && key.startsWith("key_")) || SECRET_KEY.containsMatchIn(key)

    private fun typeOf(v: Any?): String? = when (v) {
        is String -> "s"; is Int -> "i"; is Long -> "l"; is Float -> "f"; is Boolean -> "b"; is Set<*> -> "ss"; else -> null
    }

    private fun entry(key: String, v: Any?): JsonObject? {
        val t = typeOf(v) ?: return null
        val el: JsonElement = when (v) {
            is String -> com.google.gson.JsonPrimitive(v)
            is Int -> com.google.gson.JsonPrimitive(v)
            is Long -> com.google.gson.JsonPrimitive(v)
            is Float -> com.google.gson.JsonPrimitive(v)
            is Boolean -> com.google.gson.JsonPrimitive(v)
            is Set<*> -> JsonArray().also { a -> v.forEach { a.add(it.toString()) } }
            else -> return null
        }
        return JsonObject().apply { addProperty("k", key); addProperty("t", t); add("v", el) }
    }

    /** name -> typed entries, split into ordinary entries and secret ones. */
    fun export(context: Context, modules: Set<BackupModule>): Pair<Map<String, JsonArray>, Map<String, JsonArray>> {
        val plain = LinkedHashMap<String, JsonArray>()
        val secret = LinkedHashMap<String, JsonArray>()
        for (name in names(context)) {
            if (moduleOf(name) !in modules) continue
            val all = context.getSharedPreferences(name, Context.MODE_PRIVATE).all
            val p = JsonArray()
            val s = JsonArray()
            for ((k, v) in all) {
                val e = entry(k, v) ?: continue
                if (isSecret(name, k)) { if (name != "remote_ai") s.add(e) } else p.add(e)
            }
            if (p.size() > 0) plain[name] = p
            if (s.size() > 0) secret[name] = s
        }
        return plain to secret
    }

    /** Writes typed entries into a preferences file. A key whose type differs from the one now in use is left alone. */
    fun apply(context: Context, name: String, entries: JsonArray, report: BackupReport): Int {
        val prefs = context.getSharedPreferences(name, Context.MODE_PRIVATE)
        val current = prefs.all
        val ed = prefs.edit()
        var written = 0
        for (el in entries) {
            try {
                val o = el.asJsonObject
                val k = o["k"].asString
                val t = o["t"].asString
                val existing = current[k]
                if (existing != null && typeOf(existing) != t) {
                    report.skipped.add("$name.$k: the app now stores it differently, kept the current value")
                    continue
                }
                val v = o["v"]
                when (t) {
                    "s" -> ed.putString(k, v.asString)
                    "i" -> ed.putInt(k, v.asInt)
                    "l" -> ed.putLong(k, v.asLong)
                    "f" -> ed.putFloat(k, v.asFloat)
                    "b" -> ed.putBoolean(k, v.asBoolean)
                    "ss" -> ed.putStringSet(k, v.asJsonArray.map { it.asString }.toSet())
                    else -> { report.skipped.add("$name.$k: unknown value type"); continue }
                }
                written++
            } catch (e: Exception) {
                report.skipped.add("A damaged entry in $name was ignored")
            }
        }
        ed.commit() // synchronous: later steps read these values
        return written
    }

    /**
     * After a restore, makes sure nothing in the preferences can send the app into a crash: removed themes are
     * mapped to a current one, missing wallpapers are dropped, damaged JSON blobs are discarded, silly numbers reset.
     * Everything it changes is reported.
     */
    fun reconcile(context: Context, report: BackupReport, restoredNames: Collection<String>) {
        val gson = Gson()
        for (name in restoredNames) {
          try {
            val prefs = context.getSharedPreferences(name, Context.MODE_PRIVATE)
            val ed = prefs.edit()
            var changed = false
            for ((k, v) in prefs.all) {
                if (v is String && (v.trimStart().startsWith("[") || v.trimStart().startsWith("{"))) {
                    val ok = try { JsonParser.parseString(v); true } catch (e: Exception) { false }
                    if (!ok) {
                        ed.remove(k); changed = true
                        report.repaired.add("Damaged data '$k' in $name was reset")
                    }
                }
                if (v is Float && (v.isNaN() || v.isInfinite())) {
                    ed.remove(k); changed = true
                    report.repaired.add("Invalid number '$k' in $name was reset")
                }
            }
            if (name == THEME_PREFS) {
                val raw = prefs.all["theme_preset"] as? String
                if (raw != null) {
                    val mapped = ThemePreset.fromStored(raw)
                    if (mapped.name != raw) {
                        ed.putString("theme_preset", mapped.name); changed = true
                        report.repaired.add("The theme \u201C$raw\u201D no longer exists; \u201C${mapped.name.lowercase().replace('_', ' ')}\u201D is used instead. You can pick another in Settings.")
                    }
                }
                val wallpaper = prefs.all["wallpaper_path"] as? String
                if (!wallpaper.isNullOrBlank() && !File(wallpaper).exists()) {
                    val byName = File(context.filesDir, "wallpapers/${File(wallpaper).name}")
                    if (byName.exists()) ed.putString("wallpaper_path", byName.absolutePath)
                    else {
                        ed.remove("wallpaper_path")
                        report.repaired.add("The wallpaper file was not in the backup, so the wallpaper was cleared")
                    }
                    changed = true
                }
                val scale = prefs.all["font_scale"]
                if (scale is Float && (scale < 0.5f || scale > 2.5f)) {
                    ed.remove("font_scale"); changed = true
                    report.repaired.add("Text size was out of range and was reset")
                }
            }
            if (changed) ed.commit()
          } catch (e: Exception) {
            report.skipped.add("Settings in $name could not be double-checked")
          }
        }
    }

    /** Resets every settings file to defaults (used by crash recovery); notes, media and chats are not touched. */
    fun resetSettings(context: Context): Int {
        var n = 0
        for (name in names(context)) {
            if (moduleOf(name) == BackupModule.SETTINGS) {
                context.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear().commit()
                n++
            }
        }
        return n
    }
}

package com.mucephei.app.sync.backup

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.util.Base64
import com.google.gson.Gson
import com.google.gson.JsonNull
import com.google.gson.JsonObject
import java.io.File

enum class CrashKind { DATABASE, SETTINGS, BROWSER, MEMORY, STARTUP_LOOP, UNKNOWN }

enum class RecoveryAction(val title: String, val detail: String, val damage: String) {
    UNDO_RESTORE("Undo the last restore", "Puts your notes and settings back exactly as they were before the restore.", "Nothing lost except what the restore added"),
    REPAIR_DATABASE("Repair the notes database", "Checks the notes database on the next start and rescues every note it can read.", "Notes are kept; unreadable rows are the only loss"),
    RESET_SETTINGS("Reset settings to defaults", "Theme, layout and gestures go back to normal. Notes, attachments and chats stay.", "Only your appearance settings"),
    CLEAR_BROWSER_DATA("Clear Oasis browser data", "Removes cookies, saved logins and site data on the next start. Bookmarks and notes stay.", "You will need to sign in to websites again")
}

data class CrashReport(
    val time: Long,
    val kind: CrashKind,
    val summary: String,
    val technical: String,
    val startupFailures: Int,
    val recentRestore: Boolean,
    val autoFixed: List<String>,
    /** Fixes to offer, least harmful first. */
    val suggestions: List<RecoveryAction>
)

/**
 * Notices that the app did not close cleanly and helps the user out with as little damage as possible.
 *
 * Two signals: an uncaught exception (its trace is written to disk before the process dies), and a "launch in
 * progress" flag that is only cleared once the app has run for a few seconds. If that flag is still set at the next
 * start, the last launch died early (a native crash, a kill) even though no trace was written.
 *
 * Swiping the app away from the Android recents screen is neither: the user is in control and the app is already in
 * the background. So (1) the launch flag is cleared as soon as the app leaves the screen, not only after a few
 * seconds in the foreground, and (2) an exception thrown while the app is in the background after it had been on
 * screen is logged separately and does not trigger the recovery dialog (unless it points at database corruption).
 */
object CrashGuard {
    private const val PREFS = "crash_guard"
    private val gson = Gson()

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun crashFile(c: Context) = File(File(c.filesDir, "crash").apply { mkdirs() }, "last_crash.json")
    private fun backgroundCrashFile(c: Context) = File(File(c.filesDir, "crash").apply { mkdirs() }, "last_background_crash.json")

    /** Activities currently in the resumed state, and whether any activity was resumed since this process started. */
    @Volatile private var resumedActivities = 0
    @Volatile private var hasBeenOnScreen = false
    @Volatile private var launchCleared = false

    /** Real database damage must always be reported, even if it surfaced while the app was in the background. */
    private fun looksLikeCorruption(t: Throwable): Boolean =
        generateSequence(t) { it.cause }.take(8).any {
            it is android.database.sqlite.SQLiteDatabaseCorruptException ||
                it is android.database.sqlite.SQLiteDiskIOException ||
                it.message?.contains("malformed", ignoreCase = true) == true
        }

    fun install(app: Application) {
        val p = prefs(app)
        if (p.getBoolean("launching", false) && !p.getBoolean("crashed", false)) {
            // The last launch never reached "healthy" and no exception was recorded.
            p.edit().putInt("startup_failures", p.getInt("startup_failures", 0) + 1).commit()
        }
        p.edit().putBoolean("launching", true).commit()

        // The app counts as having started fine once it has been on screen and then leaves it. That covers the
        // user opening the recents screen and swiping the app away shortly after launching.
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityResumed(activity: Activity) { hasBeenOnScreen = true; resumedActivities++ }
            override fun onActivityPaused(activity: Activity) {
                resumedActivities = (resumedActivities - 1).coerceAtLeast(0)
                if (resumedActivities == 0 && !activity.isChangingConfigurations) markHealthy(app)
            }
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
            override fun onActivityStarted(activity: Activity) {}
            override fun onActivityStopped(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
        })

        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                val trace = android.util.Log.getStackTraceString(throwable).lineSequence().take(40).joinToString("\n")
                val o = JsonObject()
                o.addProperty("time", System.currentTimeMillis())
                o.addProperty("thread", thread.name)
                o.addProperty("type", throwable.javaClass.name)
                o.addProperty("message", throwable.message ?: "")
                o.addProperty("trace", trace)
                // Thrown while the app sat in the background after having been on screen (typically while it was
                // being closed from the recents screen): keep the trace for debugging, but do not raise the
                // recovery dialog for it. Startup crashes and database corruption are always reported.
                val backgroundOnly = hasBeenOnScreen && resumedActivities == 0 && !looksLikeCorruption(throwable)
                if (backgroundOnly) {
                    backgroundCrashFile(app).writeText(gson.toJson(o))
                } else {
                    crashFile(app).writeText(gson.toJson(o))
                    p.edit().putBoolean("crashed", true).putBoolean("acknowledged", false)
                        .putInt("startup_failures", p.getInt("startup_failures", 0) + if (p.getBoolean("launching", false)) 1 else 0)
                        .commit()
                }
            } catch (_: Exception) {
            }
            previous?.uncaughtException(thread, throwable)
        }
    }

    /** Call once the app has been running normally for a few seconds. */
    fun markHealthy(context: Context) {
        // Called on every pause as well as after the startup delay; only the first call per launch touches the disk.
        if (launchCleared) return
        launchCleared = true
        prefs(context).edit().putBoolean("launching", false).putInt("startup_failures", 0).commit()
    }

    fun acknowledge(context: Context) {
        prefs(context).edit().putBoolean("crashed", false).putBoolean("acknowledged", true).putInt("startup_failures", 0).commit()
        crashFile(context).delete()
    }

    private fun classify(text: String, failures: Int): CrashKind {
        val t = text.lowercase()
        return when {
            "android.database" in t || "androidx.room" in t || "sqlite" in t -> CrashKind.DATABASE
            "classcastexception" in t || "sharedpreferences" in t || "themepreferences" in t || "numberformatexception" in t -> CrashKind.SETTINGS
            "webview" in t || "chromium" in t -> CrashKind.BROWSER
            "outofmemory" in t -> CrashKind.MEMORY
            failures >= 2 -> CrashKind.STARTUP_LOOP
            else -> CrashKind.UNKNOWN
        }
    }

    /** Whether something should be checked before the database is opened this launch. */
    fun shouldCheckDatabase(context: Context): Boolean {
        val p = prefs(context)
        return p.getBoolean("repair_db_next_launch", false) || p.getInt("startup_failures", 0) >= 1 ||
            (p.getBoolean("crashed", false) && crashFile(context).takeIf { it.exists() }?.readText()?.lowercase()?.let { "sqlite" in it || "room" in it } == true)
    }

    /** Fixes that are safe to do without asking, run at launch before the UI. Returns what was done. */
    fun autoRepair(context: Context): List<String> {
        val done = mutableListOf<String>()
        val p = prefs(context)
        try {
            // Three launches in a row that never got going: the gentlest broad fix is to reset appearance settings.
            if (p.getInt("startup_failures", 0) >= 3) {
                val n = PrefsBackup.resetSettings(context)
                p.edit().putInt("startup_failures", 1).commit()
                done.add("Appearance settings were reset to defaults after repeated failed starts ($n files)")
            }
            if (p.getBoolean("clear_browser_next_launch", false)) {
                File(context.applicationInfo.dataDir, "app_webview").deleteRecursively()
                p.edit().remove("clear_browser_next_launch").commit()
                done.add("Browser data was cleared")
            }
            if (shouldCheckDatabase(context)) {
                DatabaseDoctor.repairBeforeOpen(context)?.let { done.add(it) }
                p.edit().remove("repair_db_next_launch").commit()
            }
        } catch (e: Exception) { e.printStackTrace() }
        return done
    }

    /** What went wrong last time, if anything, and what to offer. */
    fun pendingReport(context: Context, autoFixed: List<String>, undoAvailable: Boolean): CrashReport? {
        val p = prefs(context)
        val crashed = p.getBoolean("crashed", false) && !p.getBoolean("acknowledged", true)
        val failures = p.getInt("startup_failures", 0)
        if (!crashed && failures < 1) return null
        val o = try { crashFile(context).takeIf { it.exists() }?.readText()?.let { gson.fromJson(it, JsonObject::class.java) } } catch (e: Exception) { null }
        val trace = o?.get("trace")?.asString.orEmpty()
        val type = o?.get("type")?.asString.orEmpty()
        val kind = classify(trace + " " + type, failures)
        val lastRestore = context.getSharedPreferences("backup_state", Context.MODE_PRIVATE).getLong("last_restore_at", 0L)
        val time = o?.get("time")?.asLong ?: System.currentTimeMillis()
        val recent = lastRestore > 0 && time - lastRestore in 0..(45 * 60 * 1000L)

        val suggestions = mutableListOf<RecoveryAction>()
        if (recent && undoAvailable) suggestions.add(RecoveryAction.UNDO_RESTORE)
        when (kind) {
            CrashKind.DATABASE -> suggestions.add(RecoveryAction.REPAIR_DATABASE)
            CrashKind.SETTINGS -> suggestions.add(RecoveryAction.RESET_SETTINGS)
            CrashKind.BROWSER -> suggestions.add(RecoveryAction.CLEAR_BROWSER_DATA)
            CrashKind.STARTUP_LOOP, CrashKind.UNKNOWN -> {
                suggestions.add(RecoveryAction.RESET_SETTINGS)
                suggestions.add(RecoveryAction.REPAIR_DATABASE)
                suggestions.add(RecoveryAction.CLEAR_BROWSER_DATA)
            }
            CrashKind.MEMORY -> {}
        }
        if (recent && !undoAvailable) { /* nothing to undo with */ }
        val summary = when (kind) {
            CrashKind.DATABASE -> "MuCephei closed unexpectedly while reading your notes."
            CrashKind.SETTINGS -> "MuCephei closed unexpectedly because of a saved setting."
            CrashKind.BROWSER -> "MuCephei closed unexpectedly while Oasis was running."
            CrashKind.MEMORY -> "MuCephei ran out of memory and closed. Closing other apps usually helps."
            CrashKind.STARTUP_LOOP -> "MuCephei could not finish starting up the last few times."
            CrashKind.UNKNOWN -> "MuCephei closed unexpectedly last time."
        } + if (recent) " This happened soon after a restore." else ""
        val technical = if (type.isNotEmpty()) "$type: ${o?.get("message")?.asString.orEmpty()}" else "No error was recorded (the app was stopped while starting)."
        return CrashReport(time, kind, summary, technical, failures, recent, autoFixed, suggestions.distinct())
    }

    /** Runs the user's choice. Some fixes need the app to restart because the database or browser is open right now. */
    suspend fun apply(context: Context, action: RecoveryAction, engine: BackupEngine): String {
        val p = prefs(context)
        return when (action) {
            RecoveryAction.UNDO_RESTORE -> {
                val r = engine.undoLastRestore()
                if (r.ok) "Your previous state was restored. Restart the app to finish." else "The undo could not be completed: ${r.failed.firstOrNull() ?: "unknown problem"}"
            }
            RecoveryAction.REPAIR_DATABASE -> {
                p.edit().putBoolean("repair_db_next_launch", true).commit()
                "The notes database will be checked and repaired when the app restarts."
            }
            RecoveryAction.RESET_SETTINGS -> {
                val n = PrefsBackup.resetSettings(context)
                "Settings were reset ($n files). Restart the app to finish."
            }
            RecoveryAction.CLEAR_BROWSER_DATA -> {
                p.edit().putBoolean("clear_browser_next_launch", true).commit()
                "Browser data will be cleared when the app restarts."
            }
        }
    }

    /**
     * A clean relaunch: the launcher activity is started in a fresh task and this process exits normally. Used after a
     * restore, because screens hold copies of settings and chats in memory that no longer match what was just written
     * (and could save themselves back over it).
     */
    fun restartApp(context: Context) {
        markHealthy(context) // a deliberate restart is not a failed launch
        val intent = Intent().setClassName(context.packageName, "com.mucephei.app.MainActivity")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        try { context.startActivity(intent) } catch (_: Exception) {
            context.packageManager.getLaunchIntentForPackage(context.packageName)?.let {
                it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK); context.startActivity(it)
            }
        }
        (context as? android.app.Activity)?.finishAffinity()
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ Runtime.getRuntime().exit(0) }, 350)
    }
}

/** Puts browser storage and DataStore files staged by a restore into place, before anything has opened them. */
object PendingRestore {
    fun applyIfAny(context: Context) {
        val state = context.getSharedPreferences("backup_state", Context.MODE_PRIVATE)
        if (!state.getBoolean("pending_restore", false)) return
        val pending = File(context.filesDir, "pending_restore")
        try {
            File(pending, "webview").takeIf { it.exists() }?.let {
                val target = File(context.applicationInfo.dataDir, "app_webview")
                target.deleteRecursively()
                it.copyRecursively(target, overwrite = true)
            }
            File(pending, "webviewdb").takeIf { it.exists() }?.let {
                val dbDir = context.getDatabasePath("x").parentFile
                it.listFiles()?.forEach { f -> f.copyTo(File(dbDir, f.name), overwrite = true) }
            }
            File(pending, "datastore").takeIf { it.exists() }?.copyRecursively(File(context.filesDir, "datastore"), overwrite = true)
        } catch (e: Exception) {
            e.printStackTrace()
        } finally {
            pending.deleteRecursively()
            state.edit().putBoolean("pending_restore", false).commit()
        }
    }
}

/**
 * Looks at the notes database before Room opens it. A healthy file is left alone. A damaged one is copied aside, every
 * row that can still be read is saved, and a fresh database is made; the saved rows are put back once it exists.
 */
object DatabaseDoctor {
    private val gson = Gson()

    private fun cell(c: Cursor, i: Int) = when (c.getType(i)) {
        Cursor.FIELD_TYPE_NULL -> JsonNull.INSTANCE
        Cursor.FIELD_TYPE_INTEGER -> com.google.gson.JsonPrimitive(c.getLong(i))
        Cursor.FIELD_TYPE_FLOAT -> com.google.gson.JsonPrimitive(c.getDouble(i))
        Cursor.FIELD_TYPE_BLOB -> JsonObject().apply { addProperty("\$b", Base64.encodeToString(c.getBlob(i), Base64.NO_WRAP)) }
        else -> com.google.gson.JsonPrimitive(c.getString(i) ?: "")
    }

    /** Returns a sentence describing what was done, or null if nothing needed doing. */
    fun repairBeforeOpen(context: Context): String? {
        val file = context.getDatabasePath(BackupEngine.DB_NAME)
        if (!file.exists()) return null
        var healthy = false
        try {
            SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READWRITE).use { db ->
                db.rawQuery("PRAGMA quick_check", null).use { c -> healthy = c.moveToFirst() && c.getString(0) == "ok" }
                if (!healthy) {
                    try { db.execSQL("REINDEX") } catch (_: Exception) {}
                    db.rawQuery("PRAGMA quick_check", null).use { c -> healthy = c.moveToFirst() && c.getString(0) == "ok" }
                    if (healthy) return "The notes database had a damaged index; it was rebuilt"
                }
            }
        } catch (e: Exception) { healthy = false }
        if (healthy) return null

        // Salvage whatever can still be read, then start a clean database.
        val stamp = System.currentTimeMillis()
        val dir = File(context.filesDir, "backups/salvage_$stamp").apply { mkdirs() }
        var rescued = 0
        try {
            SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
                val tables = db.rawQuery("SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%' AND name NOT IN ('android_metadata','room_master_table')", null)
                    .use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }
                for (t in tables) {
                    File(dir, "$t.jsonl").bufferedWriter().use { w ->
                        try {
                            db.rawQuery("SELECT * FROM `$t`", null).use { c ->
                                while (true) {
                                    val has = try { c.moveToNext() } catch (e: Exception) { false }
                                    if (!has) break
                                    try {
                                        val row = JsonObject()
                                        for (i in 0 until c.columnCount) row.add(c.getColumnName(i), cell(c, i))
                                        w.write(gson.toJson(row)); w.newLine()
                                        if (t == "notes") rescued++
                                    } catch (_: Exception) {}
                                }
                            }
                        } catch (_: Exception) {}
                    }
                }
            }
        } catch (e: Exception) { /* even the table list is unreadable: nothing to rescue */ }
        val aside = File(context.filesDir, "backups/corrupt_$stamp").apply { mkdirs() }
        listOf("", "-wal", "-shm", "-journal").forEach { suffix ->
            val f = File(file.path + suffix)
            if (f.exists()) { f.copyTo(File(aside, f.name), overwrite = true); f.delete() }
        }
        context.getSharedPreferences("backup_state", Context.MODE_PRIVATE).edit().putString("salvage_dir", dir.absolutePath).commit()
        return "The notes database was damaged. $rescued notes were rescued into a fresh database; the damaged file was kept aside"
    }

    /** After Room has created the fresh database, put the rescued rows in. */
    fun importSalvageIfAny(context: Context, database: com.mucephei.app.data.db.AppDatabase): String? {
        val state = context.getSharedPreferences("backup_state", Context.MODE_PRIVATE)
        val path = state.getString("salvage_dir", null) ?: return null
        val dir = File(path)
        state.edit().remove("salvage_dir").commit()
        if (!dir.exists()) return null
        val report = BackupReport()
        try {
            val sdb = database.openHelper.writableDatabase
            database.runInTransaction(Runnable {
                dir.listFiles()?.filter { it.name.endsWith(".jsonl") }?.forEach { f ->
                    DbBackup.restore(sdb, f.name.removeSuffix(".jsonl"), f, false, report)
                }
            })
        } catch (e: Exception) { return "Rescued notes could not be re-imported: ${e.localizedMessage}" }
        return report.restored.joinToString("; ").ifBlank { null }
    }
}

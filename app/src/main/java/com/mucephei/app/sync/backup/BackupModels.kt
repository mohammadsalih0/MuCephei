package com.mucephei.app.sync.backup

/** The groups the user can choose between when backing up or restoring. */
enum class BackupModule(val label: String, val hint: String) {
    NOTES("Notes", "Notes, reactions and stickers, folders, attachments, drawings, voice notes"),
    SETTINGS("Appearance & settings", "Theme, wallpaper, layout, gestures, floating buttons"),
    HAVEN("Haven AI", "All chats (Haven, Ask AI), AI settings and, if you lock them, API keys"),
    OASIS("Oasis browser", "Tabs, history, bookmarks, speed dial, downloads list, cookies, saved passwords"),
    SYNC("Sync & connections", "Saved P2P connections and VPN profiles"),
    OTHER("Everything else", "Any other saved data the app keeps")
}

/** Merge keeps what is on this phone and adds/updates from the backup; Replace makes the notes match the backup. */
enum class RestoreStrategy { MERGE, REPLACE }

data class BackupOptions(
    val modules: Set<BackupModule> = BackupModule.values().toSet(),
    /** Password for the whole archive; null writes a plain archive. */
    val archivePassword: CharArray? = null,
    /** Six letters or digits that lock the API keys; null leaves the keys out of the archive. */
    val vaultPassword: CharArray? = null,
    /** An internal pre-restore snapshot: small, kept on the phone, includes keys for a lossless undo. */
    val snapshot: Boolean = false
)

data class RestoreOptions(
    val modules: Set<BackupModule> = BackupModule.values().toSet(),
    val strategy: RestoreStrategy = RestoreStrategy.MERGE,
    val makeSnapshot: Boolean = true
)

data class ModuleInfo(val notes: Int = 0, val files: Int = 0, val prefsFiles: Int = 0, val bytes: Long = 0L)

data class BackupManifest(
    val formatVersion: String = BackupFormat.VERSION,
    val createdAt: Long = System.currentTimeMillis(),
    val device: String = "",
    val androidSdk: Int = 0,
    val appVersion: String = "",
    val dbVersion: Int = 0,
    val hasVault: Boolean = false,
    val modules: Map<String, ModuleInfo> = emptyMap(),
    val skippedLargeFiles: List<String> = emptyList()
)

object BackupFormat {
    /** Written into version.txt. Archives from older versions (V2 and earlier) are still readable. */
    const val VERSION = "V2.9"
    const val VERSION_FILE = "version.txt"
    const val MANIFEST = "manifest.json"
    const val VAULT = "secrets.json"
    const val SNAPSHOT_SECRETS = "secrets_plain.json"
}

enum class ArchiveState { OK, NEEDS_PASSWORD, WRONG_PASSWORD, CORRUPT }

data class AnalyzeResult(
    val state: ArchiveState,
    val encrypted: Boolean,
    val manifest: BackupManifest? = null,
    val legacy: Boolean = false,
    val message: String? = null
)

enum class SecretsStatus { NOT_IN_ARCHIVE, NOT_REQUESTED, RESTORED, WRONG_PASSWORD }

/** What a restore did, in words the user can read. Nothing here is an exception: problems are reported, not thrown. */
class BackupReport {
    val restored = mutableListOf<String>()
    val repaired = mutableListOf<String>()
    val skipped = mutableListOf<String>()
    val failed = mutableListOf<String>()
    var secrets: SecretsStatus = SecretsStatus.NOT_REQUESTED
    var needsRestart = false
    var snapshotMade = false
    val ok: Boolean get() = failed.isEmpty()
}


// The manifest is written and read by hand, not by reflection: it survives code shrinking, and a missing or odd field
// in an older or newer archive can never crash the reader.

internal fun BackupManifest.toJson(): com.google.gson.JsonObject {
    val o = com.google.gson.JsonObject()
    o.addProperty("formatVersion", formatVersion)
    o.addProperty("createdAt", createdAt)
    o.addProperty("device", device)
    o.addProperty("androidSdk", androidSdk)
    o.addProperty("appVersion", appVersion)
    o.addProperty("dbVersion", dbVersion)
    o.addProperty("hasVault", hasVault)
    val mods = com.google.gson.JsonObject()
    for ((k, v) in modules) {
        mods.add(k, com.google.gson.JsonObject().apply {
            addProperty("notes", v.notes); addProperty("files", v.files); addProperty("prefsFiles", v.prefsFiles); addProperty("bytes", v.bytes)
        })
    }
    o.add("modules", mods)
    o.add("skippedLargeFiles", com.google.gson.JsonArray().also { a -> skippedLargeFiles.forEach { a.add(it) } })
    return o
}

internal fun manifestFromJson(o: com.google.gson.JsonObject): BackupManifest {
    fun str(n: String) = o.get(n)?.takeIf { it.isJsonPrimitive }?.asString ?: ""
    fun num(n: String) = o.get(n)?.takeIf { it.isJsonPrimitive }?.asString?.toDoubleOrNull() ?: 0.0
    val mods = LinkedHashMap<String, ModuleInfo>()
    (o.get("modules") as? com.google.gson.JsonObject)?.entrySet()?.forEach { (k, v) ->
        val m = v as? com.google.gson.JsonObject ?: return@forEach
        fun n(f: String) = m.get(f)?.takeIf { it.isJsonPrimitive }?.asString?.toDoubleOrNull() ?: 0.0
        mods[k] = ModuleInfo(n("notes").toInt(), n("files").toInt(), n("prefsFiles").toInt(), n("bytes").toLong())
    }
    val skipped = (o.get("skippedLargeFiles") as? com.google.gson.JsonArray)?.mapNotNull { runCatching { it.asString }.getOrNull() }.orEmpty()
    return BackupManifest(
        formatVersion = str("formatVersion").ifBlank { BackupFormat.VERSION },
        createdAt = num("createdAt").toLong(),
        device = str("device"),
        androidSdk = num("androidSdk").toInt(),
        appVersion = str("appVersion"),
        dbVersion = num("dbVersion").toInt(),
        hasVault = o.get("hasVault")?.takeIf { it.isJsonPrimitive }?.asBoolean ?: false,
        modules = mods,
        skippedLargeFiles = skipped
    )
}

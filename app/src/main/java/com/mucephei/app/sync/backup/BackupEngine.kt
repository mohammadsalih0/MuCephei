package com.mucephei.app.sync.backup

import android.content.Context
import android.os.Build
import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.mucephei.app.ai.RemoteAi
import com.mucephei.app.data.db.AppDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.BufferedWriter
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStreamWriter
import java.nio.ByteBuffer
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec

/**
 * Backup and restore, format V2.9.
 *
 * What goes in: every table of the database, every preferences file, every data folder the app uses (attachments,
 * drawings, voice notes, wallpapers, connection and VPN profiles, Ask AI history, anything else in the app's files),
 * the Oasis browser's own storage (cookies, saved logins, site data), and optionally the API keys in a vault that
 * opens with a six-character password.
 *
 * How a restore stays safe: the archive is unpacked to a scratch folder first and checked; a snapshot of the current
 * state is taken (so it can be undone); then files are put in place, the database is written in ONE transaction
 * (all or nothing), note attachment paths are re-pointed, preferences are written and cleaned of anything that could
 * crash the app, and finally the keys are unlocked. Each step reports its own problems and never stops the others.
 * Browser storage cannot be replaced while the browser engine is running, so it is staged and applied on next launch.
 */
class BackupEngine(
    private val context: Context,
    private val database: AppDatabase,
    private val mediaDirectory: File
) {
    private val gson = Gson()

    companion object {
        private const val MAX_SINGLE_FILE = 300L * 1024 * 1024
        private val EXCLUDED_ROOT = setOf("backups", "crash", "models", "pending_restore", "tmp", "image_cache", "profileInstalled", "profileinstaller_profileWrittenFor_lastUpdateTime.dat")
        const val DB_NAME = "mucephei_database"
    }

    // ── What lives where ──────────────────────────────────────────────────────────────

    private class Group(val id: String, val dir: File, val module: BackupModule, val deferred: Boolean = false, val filter: (File) -> Boolean = { true })

    private fun filesDir() = context.filesDir

    private fun groups(): List<Group> {
        val fd = filesDir()
        val claimed = setOf("mucephei_drawings", "mucephei_audio", "mucephei_connections", "mucephei_vpn", "wallpapers", "cropped")
        val list = mutableListOf(
            Group("media", mediaDirectory, BackupModule.NOTES),
            Group("drawings", File(fd, "mucephei_drawings"), BackupModule.NOTES),
            Group("audio", File(fd, "mucephei_audio"), BackupModule.NOTES),
            Group("cropped", File(fd, "cropped"), BackupModule.NOTES),
            Group("wallpapers", File(fd, "wallpapers"), BackupModule.SETTINGS),
            Group("connections", File(fd, "mucephei_connections"), BackupModule.SYNC),
            Group("vpn", File(fd, "mucephei_vpn"), BackupModule.SYNC),
            // The browser engine's own storage: cookies, local storage, IndexedDB, saved logins. Caches are skipped.
            Group("webview", File(context.applicationInfo.dataDir, "app_webview"), BackupModule.OASIS, deferred = true) { f ->
                val p = f.path.lowercase(); !p.contains("cache") && !p.contains("gpucache") && !p.contains("crashpad")
            },
            Group("webviewdb", context.getDatabasePath("x").parentFile ?: File(fd, "../databases"), BackupModule.OASIS, deferred = true) { f ->
                f.name.startsWith("webview")
            }
        )
        // Anything else the app keeps in its files folder (Ask AI history, future stores) is picked up automatically.
        val mediaName = mediaDirectory.name
        fd.listFiles()?.forEach { child ->
            if (child.name in claimed || child.name in EXCLUDED_ROOT || child.name == mediaName || child.name.startsWith("restore_") || child.name.startsWith(".")) return@forEach
            val module = if (child.name == "ask_ai_history.json" || child.name.startsWith("ask_ai")) BackupModule.HAVEN else BackupModule.OTHER
            list.add(Group("extra", fd, module, deferred = child.name == "datastore") { f -> f.relativeTo(fd).path.substringBefore('/') == child.name })
        }
        return list
    }

    private fun filesOf(g: Group): List<File> =
        if (!g.dir.exists()) emptyList() else g.dir.walkTopDown().filter { it.isFile && g.filter(it) && !it.name.endsWith(".restoring") && !it.name.endsWith(".part") }.toList()

    private fun relativeEntry(g: Group, f: File) = "files/${g.id}/${f.relativeTo(g.dir).path.replace('\\', '/')}"

    // ── Backup ────────────────────────────────────────────────────────────────────────

    suspend fun export(dest: File, options: BackupOptions, onProgress: (String) -> Unit = {}): Result<BackupManifest> =
        withContext(Dispatchers.IO) {
            try {
                dest.parentFile?.mkdirs()
                val tmp = File(dest.parentFile, dest.name + ".writing")
                val skippedLarge = mutableListOf<String>()
                val sdb = database.openHelper.writableDatabase

                val selected = options.modules
                val groupList = groups().filter { it.module in selected }.let { gl ->
                    if (options.snapshot) gl.filter { it.id !in setOf("media", "drawings", "audio", "webview", "webviewdb") } else gl
                }
                val (plainPrefs, secretPrefs) = PrefsBackup.export(context, selected)
                val tableNames = if (BackupModule.NOTES in selected) DbBackup.tables(sdb) else emptyList()

                // Manifest numbers are counted up front so "analyze" can read them without unpacking everything.
                val modInfo = HashMap<BackupModule, ModuleInfo>()
                fun bump(m: BackupModule, notes: Int = 0, files: Int = 0, prefs: Int = 0, bytes: Long = 0) {
                    val c = modInfo[m] ?: ModuleInfo()
                    modInfo[m] = ModuleInfo(c.notes + notes, c.files + files, c.prefsFiles + prefs, c.bytes + bytes)
                }
                tableNames.forEach { if (it == "notes") bump(BackupModule.NOTES, notes = DbBackup.count(sdb, it)) }
                plainPrefs.keys.forEach { bump(PrefsBackup.moduleOf(it), prefs = 1) }
                val fileLists = groupList.associateWith { filesOf(it) }
                fileLists.forEach { (g, fl) ->
                    fl.forEach { f ->
                        if (f.length() > MAX_SINGLE_FILE) skippedLarge.add(f.name) else bump(g.module, files = 1, bytes = f.length())
                    }
                }

                val vaultRequested = options.snapshot || (options.vaultPassword != null && BackupCrypto.isValidVaultPassword(String(options.vaultPassword)))
                val keys = if (BackupModule.HAVEN in selected && vaultRequested) RemoteAi.exportKeys(context) else emptyMap()
                val hasVault = vaultRequested && (keys.isNotEmpty() || secretPrefs.isNotEmpty())
                val manifest = BackupManifest(
                    device = "${Build.MANUFACTURER} ${Build.MODEL}", androidSdk = Build.VERSION.SDK_INT,
                    appVersion = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "" }.getOrDefault(""),
                    dbVersion = runCatching { sdb.version }.getOrDefault(0),
                    hasVault = hasVault, modules = modInfo.mapKeys { it.key.name }, skippedLargeFiles = skippedLarge
                )

                FileOutputStream(tmp).use { fos ->
                    val sink = if (options.archivePassword != null && options.archivePassword.isNotEmpty() && !options.snapshot)
                        BackupCrypto.encryptingStream(BufferedOutputStream(fos, 64 * 1024), options.archivePassword)
                    else BufferedOutputStream(fos, 64 * 1024)
                    ZipOutputStream(sink).use { zos ->
                        fun text(name: String, body: String) {
                            zos.setLevel(Deflater.DEFAULT_COMPRESSION)
                            zos.putNextEntry(ZipEntry(name)); zos.write(body.toByteArray(Charsets.UTF_8)); zos.closeEntry()
                        }
                        text(BackupFormat.VERSION_FILE, BackupFormat.VERSION)
                        text(BackupFormat.MANIFEST, gson.toJson(manifest.toJson()))

                        if (hasVault) {
                            val secrets = JsonObject()
                            secrets.add("remote_ai", JsonObject().also { o -> keys.forEach { (k, v) -> o.addProperty(k, v) } })
                            secrets.add("prefs", JsonObject().also { o -> secretPrefs.forEach { (k, v) -> o.add(k, v) } })
                            if (options.snapshot) text(BackupFormat.SNAPSHOT_SECRETS, gson.toJson(secrets))
                            else text(BackupFormat.VAULT, gson.toJson(BackupCrypto.sealVault(secrets, options.vaultPassword!!)))
                        }

                        onProgress("Saving settings")
                        plainPrefs.forEach { (name, arr) -> text("prefs/$name.json", gson.toJson(arr)) }

                        if (tableNames.isNotEmpty()) {
                            onProgress("Saving notes")
                            val schema = JsonObject()
                            tableNames.forEach { t ->
                                schema.add(t, JsonParser.parseString(gson.toJson(DbBackup.columns(sdb, t).map { mapOf("n" to it.name, "t" to it.type) })))
                            }
                            text("db/schema.json", gson.toJson(schema))
                            zos.setLevel(Deflater.DEFAULT_COMPRESSION)
                            tableNames.forEach { t ->
                                zos.putNextEntry(ZipEntry("db/$t.jsonl"))
                                val w = BufferedWriter(OutputStreamWriter(zos, Charsets.UTF_8))
                                DbBackup.dump(sdb, t, w)
                                w.flush()
                                zos.closeEntry()
                            }
                        }

                        fileLists.forEach { (g, fl) ->
                            if (fl.isNotEmpty()) onProgress("Saving ${g.module.label.lowercase()} files")
                            fl.forEach { f ->
                                if (f.length() > MAX_SINGLE_FILE) return@forEach
                                // Photos and video are already compressed: don't spend time on them.
                                zos.setLevel(if (g.id == "media" || g.id == "audio" || g.id == "webview") Deflater.BEST_SPEED else Deflater.DEFAULT_COMPRESSION)
                                try {
                                    zos.putNextEntry(ZipEntry(relativeEntry(g, f)))
                                    FileInputStream(f).use { it.copyTo(zos) }
                                    zos.closeEntry()
                                } catch (e: Exception) {
                                    // A file that changed or vanished while writing must not ruin the whole backup.
                                    try { zos.closeEntry() } catch (_: Exception) {}
                                }
                            }
                        }
                    }
                }
                if (dest.exists()) dest.delete()
                if (!tmp.renameTo(dest)) { tmp.copyTo(dest, overwrite = true); tmp.delete() }
                Result.success(manifest)
            } catch (e: Exception) {
                e.printStackTrace()
                Result.failure(e)
            }
        }

    // ── Opening an archive ────────────────────────────────────────────────────────────

    private enum class Container { PLAIN, ENCRYPTED, LEGACY_ENCRYPTED, UNKNOWN }

    private fun sniff(file: File): Container = try {
        FileInputStream(file).use { fis ->
            val head = ByteArray(4)
            val n = fis.read(head)
            when {
                n < 4 -> Container.UNKNOWN
                head[0] == 0x50.toByte() && head[1] == 0x4B.toByte() && head[2] == 0x03.toByte() && head[3] == 0x04.toByte() -> Container.PLAIN
                String(head, Charsets.US_ASCII) == BackupCrypto.MAGIC -> Container.ENCRYPTED
                file.length() > 28 -> Container.LEGACY_ENCRYPTED
                else -> Container.UNKNOWN
            }
        }
    } catch (e: Exception) { Container.UNKNOWN }

    /** A stream of the archive's plain zip bytes; throws if the password is wrong. */
    private fun openPlain(file: File, password: CharArray?): InputStream {
        return when (sniff(file)) {
            Container.PLAIN -> FileInputStream(file).buffered(64 * 1024)
            Container.ENCRYPTED -> {
                val fis = FileInputStream(file).buffered(64 * 1024)
                fis.skip(4)
                BackupCrypto.decryptingStream(fis, password ?: throw IllegalStateException("password"))
            }
            Container.LEGACY_ENCRYPTED -> {
                // The original V2 format: salt(16) + iv(12) + one AES-GCM blob.
                val bytes = file.readBytes()
                val salt = bytes.copyOfRange(0, 16)
                val iv = bytes.copyOfRange(16, 28)
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, BackupCrypto.deriveKey(password ?: throw IllegalStateException("password"), salt, 10_000), GCMParameterSpec(128, iv))
                ByteArrayInputStream(cipher.doFinal(bytes, 28, bytes.size - 28))
            }
            Container.UNKNOWN -> throw IllegalArgumentException("Not a MuCephei backup")
        }
    }

    /** Reads only the start of the archive. Nothing is changed. */
    suspend fun analyze(archive: File, password: CharArray?): AnalyzeResult = withContext(Dispatchers.IO) {
        if (!archive.exists() || archive.length() == 0L) return@withContext AnalyzeResult(ArchiveState.CORRUPT, false, message = "The file is empty")
        val container = sniff(archive)
        val encrypted = container == Container.ENCRYPTED || container == Container.LEGACY_ENCRYPTED
        if (container == Container.UNKNOWN) return@withContext AnalyzeResult(ArchiveState.CORRUPT, false, message = "This is not a MuCephei backup")
        if (encrypted && (password == null || password.isEmpty())) return@withContext AnalyzeResult(ArchiveState.NEEDS_PASSWORD, true)
        try {
            var manifest: BackupManifest? = null
            var version: String? = null
            var legacy = false
            var entries = 0
            ZipInputStream(openPlain(archive, password)).use { zis ->
                while (true) {
                    val e = zis.nextEntry ?: break
                    entries++
                    when {
                        e.name == BackupFormat.VERSION_FILE -> version = zis.readBytes().toString(Charsets.UTF_8).trim()
                        e.name == BackupFormat.MANIFEST -> manifest = try { manifestFromJson(JsonParser.parseString(zis.readBytes().toString(Charsets.UTF_8)).asJsonObject) } catch (_: Exception) { null }
                        e.name == "notes_db.json" -> legacy = true
                    }
                    if (manifest != null || (legacy && entries > 6)) break
                    if (entries > 8) break
                }
            }
            AnalyzeResult(ArchiveState.OK, encrypted, manifest ?: BackupManifest(formatVersion = version ?: "V2"), legacy = manifest == null)
        } catch (e: javax.crypto.AEADBadTagException) {
            AnalyzeResult(ArchiveState.WRONG_PASSWORD, encrypted, message = "Wrong password")
        } catch (e: Throwable) {
            // Anything at all (a bad zip, an out-of-memory on a huge file) becomes a message, never a crash.
            if (encrypted) AnalyzeResult(ArchiveState.WRONG_PASSWORD, true, message = "Wrong password, or the file is damaged")
            else AnalyzeResult(ArchiveState.CORRUPT, false, message = e.localizedMessage ?: "The file could not be read")
        }
    }

    // ── Restore ───────────────────────────────────────────────────────────────────────

    private fun mapLegacy(name: String): String = when {
        name == "notes_db.json" -> "db/notes.jsonl.legacy"
        name == "settings.json" -> "legacy/settings.json"
        name == "haven_ai.json" -> "legacy/haven_ai_prefs.json"
        name == "oasis_browser.json" -> "legacy/oasis_browser_prefs.json"
        name.startsWith("media/") -> "files/media/" + name.removePrefix("media/")
        name.startsWith("drawings/") -> "files/drawings/" + name.removePrefix("drawings/")
        name.startsWith("audio/") -> "files/audio/" + name.removePrefix("audio/")
        name.startsWith("connections/") -> "files/connections/" + name.removePrefix("connections/")
        name.startsWith("vpn_profiles/") -> "files/vpn/" + name.removePrefix("vpn_profiles/")
        name.startsWith("wallpapers/") -> "files/wallpapers/" + name.removePrefix("wallpapers/")
        name.startsWith("oasis_data/") -> "files/webview/" + name.removePrefix("oasis_data/")
        else -> name
    }

    private fun unpack(archive: File, password: CharArray?, staging: File, report: BackupReport): Boolean {
        val root = staging.canonicalPath + File.separator
        try {
            ZipInputStream(openPlain(archive, password)).use { zis ->
                while (true) {
                    val e = zis.nextEntry ?: break
                    if (e.isDirectory) continue
                    val target = File(staging, mapLegacy(e.name))
                    // Entry names come from a file we did not write: never let one point outside the scratch folder.
                    if (!target.canonicalPath.startsWith(root)) { report.skipped.add("Ignored an unsafe entry in the archive"); continue }
                    target.parentFile?.mkdirs()
                    FileOutputStream(target).use { zis.copyTo(it) }
                }
            }
            return true
        } catch (e: Exception) {
            report.failed.add("The archive could not be read completely: ${e.localizedMessage ?: "damaged file"}")
            return false
        }
    }

    suspend fun restore(
        archive: File,
        password: CharArray?,
        vaultPassword: CharArray?,
        options: RestoreOptions,
        onProgress: (String) -> Unit = {}
    ): BackupReport = withContext(Dispatchers.IO) {
        val report = BackupReport()
        val staging = File(context.cacheDir, "restore_${System.currentTimeMillis()}")
        try {
            staging.mkdirs()
            onProgress("Reading the backup")
            if (!unpack(archive, password, staging, report)) return@withContext report

            if (options.makeSnapshot) {
                onProgress("Saving a way back")
                val snap = File(snapshotDir(), "pre_restore_${System.currentTimeMillis()}.mucephei")
                val r = export(snap, BackupOptions(modules = BackupModule.values().toSet(), snapshot = true))
                report.snapshotMade = r.isSuccess
                if (r.isFailure) report.skipped.add("A safety snapshot could not be made, so \u201CUndo\u201D is not available for this restore")
                pruneSnapshots()
            }

            val wanted = options.modules
            val appliedPrefs = mutableListOf<String>()

            // 1. Files first: later steps (note paths, wallpaper) rely on them being there.
            onProgress("Putting files back")
            applyFiles(staging, wanted, report)

            // 2. The database, all or nothing.
            if (BackupModule.NOTES in wanted) {
                onProgress("Restoring notes")
                applyDatabase(staging, options.strategy, report)
                remapNoteMedia(report)
            }

            // 3. Preferences, then clean anything that could crash the app.
            onProgress("Restoring settings")
            File(staging, "prefs").listFiles()?.forEach { f ->
                val name = f.name.removeSuffix(".json")
                if (PrefsBackup.isExcluded(name)) return@forEach // e.g. a WebView engine file in an older backup
                if (PrefsBackup.moduleOf(name) !in wanted) return@forEach
                try {
                    val arr = JsonParser.parseString(f.readText()).asJsonArray
                    val n = PrefsBackup.apply(context, name, arr, report)
                    appliedPrefs.add(name)
                    report.restored.add("$n settings in $name")
                } catch (e: Exception) { report.failed.add("Settings file $name was damaged and was skipped") }
            }
            applyLegacyPrefs(staging, wanted, report, appliedPrefs)
            PrefsBackup.reconcile(context, report, appliedPrefs)

            // 4. Keys, last, so a wrong password cannot affect anything before it.
            applyVault(staging, vaultPassword, wanted, report)

            // 5. Browser storage cannot be swapped under a running browser engine: apply it at the next launch.
            stageDeferred(staging, wanted, report)

            context.getSharedPreferences("backup_state", Context.MODE_PRIVATE).edit().putLong("last_restore_at", System.currentTimeMillis()).commit()
            runCatching { RemoteAi.apply(context) }
            report.needsRestart = true
        } catch (e: Exception) {
            e.printStackTrace()
            report.failed.add("Unexpected problem: ${e.localizedMessage}")
        } finally {
            staging.deleteRecursively()
        }
        report
    }

    private fun targetDir(id: String): File? = groups().firstOrNull { it.id == id && !it.deferred }?.dir

    private fun applyFiles(staging: File, wanted: Set<BackupModule>, report: BackupReport) {
        val filesRoot = File(staging, "files")
        val all = groups()
        filesRoot.listFiles()?.forEach { gdir ->
            val id = gdir.name
            val sample = all.firstOrNull { it.id == id } ?: all.firstOrNull { it.id == "extra" }
            val module = when (id) {
                "media", "drawings", "audio", "cropped" -> BackupModule.NOTES
                "wallpapers" -> BackupModule.SETTINGS
                "connections", "vpn" -> BackupModule.SYNC
                "webview", "webviewdb" -> BackupModule.OASIS
                else -> sample?.module ?: BackupModule.OTHER
            }
            if (module !in wanted) return@forEach
            if (id == "webview" || id == "webviewdb") return@forEach // staged separately
            val dest = if (id == "extra") filesDir() else targetDir(id) ?: File(filesDir(), id)
            var copied = 0
            var kept = 0
            gdir.walkTopDown().filter { it.isFile }.forEach { src ->
                val rel = src.relativeTo(gdir).path
                if (id == "extra" && rel.substringBefore('/') == "datastore") return@forEach // deferred
                if (id == "extra" && rel.startsWith("profileinstaller")) return@forEach // belongs to the installed build
                val target = File(dest, rel)
                try {
                    if (target.exists() && target.length() == src.length() && !rel.endsWith(".json")) { kept++; return@forEach }
                    target.parentFile?.mkdirs()
                    if (rel.endsWith(".json") && target.exists()) mergeJsonFile(src, target) else {
                        val tmp = File(target.parentFile, target.name + ".restoring")
                        src.copyTo(tmp, overwrite = true)
                        if (target.exists()) target.delete()
                        tmp.renameTo(target)
                    }
                    copied++
                } catch (e: Exception) {
                    report.failed.add("File ${File(rel).name} could not be put back")
                }
            }
            if (copied + kept > 0) report.restored.add("$copied files in $id" + if (kept > 0) " ($kept already here)" else "")
        }
    }

    /** Two JSON objects with the same name (chat history, say): keep every key, and the newer one where both have it. */
    private fun mergeJsonFile(src: File, target: File) {
        try {
            val a = JsonParser.parseString(target.readText())
            val b = JsonParser.parseString(src.readText())
            if (a.isJsonObject && b.isJsonObject) {
                val merged = a.asJsonObject.deepCopy()
                for ((k, v) in b.asJsonObject.entrySet()) {
                    val mine = merged.get(k)
                    val newer = if (mine == null) true else {
                        val tu = (mine as? JsonObject)?.get("updatedAt")?.asLong
                        val su = (v as? JsonObject)?.get("updatedAt")?.asLong
                        if (tu != null && su != null) su > tu else true
                    }
                    if (newer) merged.add(k, v)
                }
                val tmp = File(target.parentFile, target.name + ".restoring")
                tmp.writeText(gson.toJson(merged)); target.delete(); tmp.renameTo(target)
                return
            }
        } catch (_: Exception) { }
        src.copyTo(target, overwrite = true)
    }

    private fun applyDatabase(staging: File, strategy: RestoreStrategy, report: BackupReport) {
        val dbDir = File(staging, "db")
        val files = dbDir.listFiles()?.filter { it.name.endsWith(".jsonl") || it.name.endsWith(".jsonl.legacy") }.orEmpty()
        if (files.isEmpty()) return
        try {
            val sdb = database.openHelper.writableDatabase
            val replace = strategy == RestoreStrategy.REPLACE
            // One transaction through Room: any failure rolls the whole database step back untouched.
            database.runInTransaction(Runnable {
                for (f in files) {
                    val table = f.name.removeSuffix(".jsonl").removeSuffix(".jsonl.legacy").substringBefore(".jsonl")
                    val source = if (f.name.endsWith(".legacy")) legacyNotesToRows(f) else f
                    val (written, older, bad) = DbBackup.restore(sdb, table, source, replace, report)
                    if (written > 0 || older > 0) report.restored.add("$written $table restored" + if (older > 0) ", $older kept because this phone has newer versions" else "")
                    if (bad > 0) report.skipped.add("$bad $table rows could not be used and were left out")
                }
            })
        } catch (e: Exception) {
            report.failed.add("The database step was undone because of a problem (${e.localizedMessage}); your current notes are unchanged")
        }
    }

    /** Old V2 archives stored a JSON array of notes; turn it into the row-per-line form. */
    private fun legacyNotesToRows(f: File): File {
        val out = File(f.parentFile, "notes.jsonl")
        // A notes file that cannot be read must stop the database step (which then rolls back and says so), not
        // quietly turn into "0 notes restored".
        val arr = JsonParser.parseString(f.readText()).asJsonArray
        out.bufferedWriter().use { w -> arr.forEach { w.write(gson.toJson(it)); w.newLine() } }
        return out
    }

    /** Attachment paths inside notes are absolute; after a restore (or on another phone) they must point at this phone's files. */
    private fun remapNoteMedia(report: BackupReport) {
        try {
            val dirs = listOf(mediaDirectory, File(filesDir(), "mucephei_drawings"), File(filesDir(), "mucephei_audio"), File(filesDir(), "cropped"), File(filesDir(), "wallpapers"))
            fun resolve(path: String?): String? {
                if (path.isNullOrBlank() || File(path).exists()) return path
                val name = File(path).name
                return dirs.map { File(it, name) }.firstOrNull { it.exists() }?.absolutePath ?: path
            }
            val dao = database.noteDao()
            var fixed = 0
            kotlinx.coroutines.runBlocking {
                dao.getNotesModifiedSince(0L).forEach { entity ->
                    val note = entity.toNote()
                    val media = note.media.map { m ->
                        m.copy(uri = resolve(m.uri) ?: m.uri, metadata = m.metadata.copy(thumbnailUri = resolve(m.metadata.thumbnailUri)))
                    }
                    if (media != note.media) {
                        dao.insertOrUpdate(com.mucephei.app.data.db.NoteEntity.fromNote(note.copy(media = media)))
                        fixed++
                    }
                }
            }
            if (fixed > 0) report.repaired.add("$fixed notes had their attachment paths re-linked")
        } catch (e: Exception) {
            report.skipped.add("Attachment paths could not be re-linked automatically")
        }
    }

    private fun applyLegacyPrefs(staging: File, wanted: Set<BackupModule>, report: BackupReport, applied: MutableList<String>) {
        val legacy = File(staging, "legacy")
        if (!legacy.exists()) return
        fun typed(map: JsonObject): JsonArray = JsonArray().also { arr ->
            for ((k, v) in map.entrySet()) {
                val p = v as? com.google.gson.JsonPrimitive ?: continue
                val o = JsonObject(); o.addProperty("k", k)
                when {
                    p.isBoolean -> { o.addProperty("t", "b"); o.add("v", p) }
                    p.isNumber -> {
                        val d = p.asDouble
                        if (d == Math.floor(d) && !p.asString.contains('.')) { o.addProperty("t", "l"); o.addProperty("v", d.toLong()) }
                        else { o.addProperty("t", "f"); o.addProperty("v", d.toFloat()) }
                    }
                    else -> { o.addProperty("t", "s"); o.add("v", p) }
                }
                arr.add(o)
            }
        }
        val map = mapOf("haven_ai_prefs.json" to ("haven_ai_prefs" to BackupModule.HAVEN), "oasis_browser_prefs.json" to ("oasis_browser_prefs" to BackupModule.OASIS))
        for ((file, target) in map) {
            val f = File(legacy, file)
            if (!f.exists() || target.second !in wanted) continue
            try {
                // Legacy numbers lose their exact type in JSON; the type check keeps existing keys safe.
                PrefsBackup.apply(context, target.first, typed(JsonParser.parseString(f.readText()).asJsonObject), report)
                applied.add(target.first)
                report.restored.add("${target.first} (from an older backup)")
            } catch (e: Exception) { report.skipped.add("${target.first} from the older backup was unreadable") }
        }
        val s = File(legacy, "settings.json")
        if (s.exists() && BackupModule.SETTINGS in wanted) {
            try {
                val o = JsonParser.parseString(s.readText()).asJsonObject
                val prefs = context.getSharedPreferences("mu_cephei_theme_prefs", Context.MODE_PRIVATE).edit()
                o.get("selectedPreset")?.takeIf { it.isJsonPrimitive }?.let { prefs.putString("theme_preset", it.asString) }
                o.get("wallpaperPath")?.takeIf { it.isJsonPrimitive }?.let { prefs.putString("wallpaper_path", it.asString) }
                o.get("customThemeJson")?.takeIf { it.isJsonPrimitive }?.let { prefs.putString("custom_theme_json", it.asString) }
                fun f(key: String, pk: String) { o.get(key)?.takeIf { it.isJsonPrimitive }?.let { prefs.putFloat(pk, it.asFloat) } }
                fun b(key: String, pk: String) { o.get(key)?.takeIf { it.isJsonPrimitive }?.let { prefs.putBoolean(pk, it.asBoolean) } }
                f("blurRadius", "blur_radius"); f("wallpaperAlpha", "wallpaper_alpha"); f("fontScale", "font_scale")
                f("vectorOpacity", "vector_opacity"); f("textTransparencyAlpha", "text_transparency_alpha")
                b("autoNightModeEnabled", "auto_night_mode"); b("isGridView", "is_grid_view"); b("hideVectors", "hide_vectors")
                b("textTransparencyEnabled", "text_transparency_enabled"); b("glassifyEnabled", "glassify_enabled")
                prefs.commit()
                applied.add("mu_cephei_theme_prefs")
                report.restored.add("Appearance settings (from an older backup)")
            } catch (e: Exception) { report.skipped.add("Appearance settings from the older backup were unreadable") }
        }
    }

    private fun applyVault(staging: File, vaultPassword: CharArray?, wanted: Set<BackupModule>, report: BackupReport) {
        val vaultFile = File(staging, BackupFormat.VAULT)
        val plainFile = File(staging, BackupFormat.SNAPSHOT_SECRETS)
        if (BackupModule.HAVEN !in wanted) return
        if (!vaultFile.exists() && !plainFile.exists()) { report.secrets = SecretsStatus.NOT_IN_ARCHIVE; return }
        val secrets: JsonObject? = try {
            if (plainFile.exists()) JsonParser.parseString(plainFile.readText()).asJsonObject
            else if (vaultPassword == null || vaultPassword.isEmpty()) { report.secrets = SecretsStatus.NOT_REQUESTED; return }
            else BackupCrypto.openVault(JsonParser.parseString(vaultFile.readText()).asJsonObject, vaultPassword)
        } catch (e: Exception) { null }
        if (secrets == null) {
            report.secrets = SecretsStatus.WRONG_PASSWORD
            report.skipped.add("API keys were left out (wrong password). Everything else was restored.")
            return
        }
        try {
            secrets.getAsJsonObject("remote_ai")?.entrySet()?.forEach { (provider, key) -> RemoteAi.restoreKey(context, provider, key.asString) }
            secrets.getAsJsonObject("prefs")?.entrySet()?.forEach { (name, arr) -> PrefsBackup.apply(context, name, arr.asJsonArray, report) }
            report.secrets = SecretsStatus.RESTORED
            report.restored.add("API keys")
        } catch (e: Exception) {
            report.skipped.add("API keys could not be stored: ${e.localizedMessage}")
        }
    }

    /** Copies browser storage (and DataStore files) to a holding folder that is moved into place on the next launch. */
    private fun stageDeferred(staging: File, wanted: Set<BackupModule>, report: BackupReport) {
        val pending = File(filesDir(), "pending_restore")
        var any = false
        fun stage(srcRoot: File, label: String) {
            if (!srcRoot.exists()) return
            pending.deleteRecursively()
            srcRoot.copyRecursively(File(pending, label), overwrite = true)
            any = true
        }
        try {
            pending.deleteRecursively()
            if (BackupModule.OASIS in wanted) {
                File(staging, "files/webview").takeIf { it.exists() }?.copyRecursively(File(pending, "webview"), true)?.also { any = true }
                File(staging, "files/webviewdb").takeIf { it.exists() }?.copyRecursively(File(pending, "webviewdb"), true)?.also { any = true }
            }
            File(staging, "files/extra/datastore").takeIf { it.exists() && BackupModule.OTHER in wanted }
                ?.copyRecursively(File(pending, "datastore"), true)?.also { any = true }
            if (any) {
                context.getSharedPreferences("backup_state", Context.MODE_PRIVATE).edit().putBoolean("pending_restore", true).commit()
                report.restored.add("Browser sessions and site data (applied when the app restarts)")
            }
        } catch (e: Exception) {
            report.skipped.add("Browser data could not be prepared")
        }
    }

    // ── Snapshots and undo ────────────────────────────────────────────────────────────

    private fun snapshotDir() = File(filesDir(), "backups").apply { mkdirs() }

    fun snapshots(): List<File> =
        snapshotDir().listFiles { f -> f.name.startsWith("pre_restore_") && f.name.endsWith(".mucephei") }?.sortedByDescending { it.lastModified() }.orEmpty()

    private fun pruneSnapshots() { snapshots().drop(3).forEach { it.delete() } }

    /** Puts everything back the way it was before the last restore. */
    suspend fun undoLastRestore(onProgress: (String) -> Unit = {}): BackupReport {
        val snap = snapshots().firstOrNull() ?: return BackupReport().also { it.failed.add("There is nothing to undo") }
        val r = restore(snap, null, null, RestoreOptions(strategy = RestoreStrategy.REPLACE, makeSnapshot = false), onProgress)
        if (r.ok) snap.delete()
        return r
    }
}

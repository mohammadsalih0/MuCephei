package com.mucephei.app.sync.backup

import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonParser
import java.io.BufferedOutputStream
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * The legacy (V1 / V2 `.mucephi`) backup reader.
 *
 * It only READS. It never touches the database, the preferences or the media folders. Its one output is a clean,
 * plain zip in a scratch file that [BackupEngine] (the V2.9 engine) then analyses and restores with its own rules:
 * safety snapshot, per-module choice, merge or replace, one database transaction, newer-version-wins.
 *
 * What the reader adds on top of the V2.9 engine's built-in tolerance for old archives:
 *  - it is chosen on purpose by the person, so a damaged old file is reported as damaged, not guessed at;
 *  - it checks the notes file before anything is applied (a notes file that cannot be parsed is an error, not "0 notes");
 *  - it drops entries it does not know and entries whose names try to leave the archive;
 *  - it tells the person what it found.
 *
 * Old container formats it understands:
 *  - plain zip (starts with "PK\u0003\u0004");
 *  - encrypted: salt(16) + iv(12) + AES-256-GCM(ciphertext + 16-byte tag), key = PBKDF2-HMAC-SHA256, 10,000 rounds.
 *
 * Old content it understands (names are the ones written by `EncryptedBackupEngine`):
 *  version.txt / label.txt, notes_db.json, settings.json, haven_ai.json, oasis_browser.json,
 *  media/, drawings/, audio/, connections/, vpn_profiles/, wallpapers/, oasis_data/.
 */
object LegacyBackupReader {

    enum class State { OK, NEEDS_PASSWORD, WRONG_PASSWORD, NOT_LEGACY, TOO_LARGE, CORRUPT }

    data class Result(
        val state: State,
        /** "V1", "V2" or whatever the archive said. */
        val label: String? = null,
        val notes: Int = 0,
        val notesLeftOut: Int = 0,
        val files: Int = 0,
        val entriesLeftOut: Int = 0,
        val message: String? = null
    ) {
        val ok: Boolean get() = state == State.OK

        /** One or two plain sentences for the dialog. */
        fun summary(): String = buildString {
            append("Read with the legacy reader (").append(label ?: "older format").append("): ")
            append(notes).append(if (notes == 1) " note" else " notes")
            append(", ").append(files).append(if (files == 1) " file" else " files")
            if (notesLeftOut > 0) append(". ").append(notesLeftOut).append(" notes without an id were left out")
            if (entriesLeftOut > 0) append(". ").append(entriesLeftOut).append(" unknown or unsafe entries were ignored")
            append(". Nothing has been changed yet.")
        }
    }

    private const val SALT_SIZE = 16
    private const val IV_SIZE = 12
    private const val TAG_BITS = 128
    private const val ITERATIONS = 10_000
    /** The old format is one AES-GCM blob, so it must be decrypted in memory. Refuse what would not fit. */
    private const val MAX_ENCRYPTED_BYTES = 200L * 1024 * 1024
    private const val MAX_NOTES_JSON = 64L * 1024 * 1024
    private const val MAX_TOTAL_BYTES = 8L * 1024 * 1024 * 1024

    private val gson = Gson()

    private val PLAIN_FILES = setOf("notes_db.json", "settings.json", "haven_ai.json", "oasis_browser.json")
    private val FOLDERS = listOf("media/", "drawings/", "audio/", "connections/", "vpn_profiles/", "wallpapers/", "oasis_data/")

    private fun isZip(h: ByteArray) =
        h.size >= 4 && h[0] == 0x50.toByte() && h[1] == 0x4B.toByte() && h[2] == 0x03.toByte() && h[3] == 0x04.toByte()

    /** An entry name is safe if it is relative and has no "..", and is not empty. */
    internal fun safeName(raw: String): String? {
        val n = raw.replace('\\', '/').trimStart('/')
        if (n.isBlank() || raw.startsWith("/") || raw.startsWith("\\")) return null
        if (n.split('/').any { it == ".." || it == "." }) return null
        if (n.contains('\u0000')) return null
        return n
    }

    private fun known(name: String) = name in PLAIN_FILES || name == "version.txt" || name == "label.txt" || FOLDERS.any { name.startsWith(it) }

    /**
     * Reads [archive] and writes a plain V2-layout zip to [out]. [out] is only created when the result is OK.
     * [password] is needed only for the encrypted container.
     */
    fun read(archive: File, password: CharArray?, out: File): Result {
        val tmp = File(out.parentFile, out.name + ".writing")
        try {
            if (!archive.exists() || archive.length() == 0L) return Result(State.CORRUPT, message = "The file is empty")

            val head = ByteArray(4)
            val headLen = FileInputStream(archive).use { it.read(head) }
            if (headLen < 4) return Result(State.NOT_LEGACY, message = "This is not a MuCephei backup")
            if (String(head, Charsets.US_ASCII) == BackupCrypto.MAGIC) {
                return Result(State.NOT_LEGACY, message = "This backup was made by the current version. Turn the older-backup option off to restore it.")
            }

            // Open the plain zip bytes: directly, or after decrypting the old container.
            var decrypted: ByteArray? = null
            if (!isZip(head)) {
                if (archive.length() <= SALT_SIZE + IV_SIZE + 16) return Result(State.NOT_LEGACY, message = "This is not a MuCephei backup")
                if (password == null || password.isEmpty()) return Result(State.NEEDS_PASSWORD)
                if (archive.length() > MAX_ENCRYPTED_BYTES) {
                    return Result(State.TOO_LARGE, message = "This older encrypted backup is too large to open on this phone (${archive.length() / (1024 * 1024)} MB). Use a smaller backup or restore it on a phone with more memory.")
                }
                val bytes = archive.readBytes()
                val salt = bytes.copyOfRange(0, SALT_SIZE)
                val iv = bytes.copyOfRange(SALT_SIZE, SALT_SIZE + IV_SIZE)
                val key = SecretKeySpec(
                    SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(password, salt, ITERATIONS, 256)).encoded,
                    "AES"
                )
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
                val plain = try {
                    cipher.doFinal(bytes, SALT_SIZE + IV_SIZE, bytes.size - SALT_SIZE - IV_SIZE)
                } catch (e: AEADBadTagException) {
                    return Result(State.WRONG_PASSWORD, message = "Wrong password")
                }
                if (!isZip(plain)) return Result(State.WRONG_PASSWORD, message = "Wrong password, or the file is damaged")
                decrypted = plain
            }
            fun open(): InputStream = decrypted?.let { ByteArrayInputStream(it) } ?: FileInputStream(archive).buffered(64 * 1024)

            // Pass 1: the label, so the output can say V1 or V2 honestly.
            var label: String? = null
            ZipInputStream(open()).use { zis ->
                while (true) {
                    val e = zis.nextEntry ?: break
                    if (e.name == "version.txt" || e.name == "label.txt") {
                        val v = zis.readBytes().toString(Charsets.UTF_8).trim()
                        if (v.isNotBlank()) { label = v; break }
                    }
                }
            }
            val finalLabel = label ?: "V1"

            // Pass 2: copy what is known and safe into a clean zip.
            tmp.parentFile?.mkdirs()
            var notes = 0
            var notesLeftOut = 0
            var files = 0
            var leftOut = 0
            var total = 0L
            var sawContent = false
            var sawNotesFile = false

            ZipOutputStream(BufferedOutputStream(FileOutputStream(tmp), 64 * 1024)).use { zos ->
                fun putText(name: String, body: String) {
                    zos.setLevel(Deflater.DEFAULT_COMPRESSION)
                    zos.putNextEntry(ZipEntry(name)); zos.write(body.toByteArray(Charsets.UTF_8)); zos.closeEntry()
                }
                putText("version.txt", finalLabel)

                ZipInputStream(open()).use { zis ->
                    while (true) {
                        val e: ZipEntry = zis.nextEntry ?: break
                        if (e.isDirectory) continue
                        val name = safeName(e.name)
                        if (name == null || !known(name)) { leftOut++; continue }
                        if (name == "version.txt" || name == "label.txt") continue

                        if (name == "notes_db.json") {
                            sawNotesFile = true
                            sawContent = true
                            val raw = readLimited(zis, MAX_NOTES_JSON)
                                ?: return Result(State.TOO_LARGE, finalLabel, message = "The notes file inside this backup is unusually large, so it was not opened")
                            val arr: JsonArray = try {
                                JsonParser.parseString(raw.toString(Charsets.UTF_8)).asJsonArray
                            } catch (ex: Exception) {
                                return Result(State.CORRUPT, finalLabel, message = "The notes inside this backup are damaged and cannot be read, so nothing was restored")
                            }
                            val clean = JsonArray()
                            for (el in arr) {
                                val o = el.takeIf { it.isJsonObject }?.asJsonObject
                                val id = o?.get("id")?.takeIf { it.isJsonPrimitive }?.asString
                                if (o == null || id.isNullOrBlank()) { notesLeftOut++ } else { clean.add(o); notes++ }
                            }
                            putText("notes_db.json", gson.toJson(clean))
                            continue
                        }

                        total += copyEntry(zis, zos, name)
                        if (total > MAX_TOTAL_BYTES) return Result(State.CORRUPT, finalLabel, message = "This backup unpacks to an unreasonable size, so it was not opened")
                        sawContent = true
                        files++
                    }
                }
            }

            if (!sawContent) {
                tmp.delete()
                return Result(State.NOT_LEGACY, finalLabel, message = "No MuCephei data was found in this file")
            }
            if (out.exists()) out.delete()
            if (!tmp.renameTo(out)) { tmp.copyTo(out, overwrite = true); tmp.delete() }
            // Files here counts everything except the notes file, settings are files of one entry each.
            return Result(State.OK, finalLabel, notes, notesLeftOut, files, leftOut)
        } catch (e: OutOfMemoryError) {
            return Result(State.TOO_LARGE, message = "This backup is too large to open in memory on this phone")
        } catch (e: Throwable) {
            return Result(State.CORRUPT, message = e.localizedMessage ?: "The file could not be read")
        } finally {
            if (tmp.exists()) tmp.delete()
        }
    }

    private fun copyEntry(zis: ZipInputStream, zos: ZipOutputStream, name: String): Long {
        val fast = name.startsWith("media/") || name.startsWith("audio/") || name.startsWith("oasis_data/")
        zos.setLevel(if (fast) Deflater.BEST_SPEED else Deflater.DEFAULT_COMPRESSION)
        zos.putNextEntry(ZipEntry(name))
        var n = 0L
        val buf = ByteArray(32 * 1024)
        while (true) {
            val r = zis.read(buf)
            if (r < 0) break
            zos.write(buf, 0, r); n += r
        }
        zos.closeEntry()
        return n
    }

    /** Reads at most [limit] bytes; null if the entry is bigger. */
    private fun readLimited(zis: InputStream, limit: Long): ByteArray? {
        val bos = java.io.ByteArrayOutputStream()
        val buf = ByteArray(32 * 1024)
        var n = 0L
        while (true) {
            val r = zis.read(buf)
            if (r < 0) break
            n += r
            if (n > limit) return null
            bos.write(buf, 0, r)
        }
        return bos.toByteArray()
    }
}

package com.mucephei.app.util

import java.io.File
import java.security.SecureRandom

/**
 * Safe destination names for files copied into the media folder.
 *
 * A name that comes from another app (a share intent, a content provider, a peer) is untrusted: it may contain path
 * separators ("../../x"), control characters, or simply be the same as a file that is already there. Before this
 * helper, a second "image.jpg" silently replaced the first note's attachment.
 *
 * The first file keeps its exact original name (the app shows names to the person). A later file with the same name
 * gets a short random suffix before the extension: "image_k3f9a2.jpg".
 */
object MediaNames {
    private val random = SecureRandom()
    private const val MAX_BASE = 100
    private const val MAX_EXT = 12
    private val BAD = Regex("[\\u0000-\\u001F\\u007F<>:\"|?*\\\\/]")

    /** The display-safe version of [raw]: no folders, no control characters, bounded length, never empty. */
    fun sanitize(raw: String?, fallback: String = "file"): String {
        var n = (raw ?: "").substringAfterLast('/').substringAfterLast('\\')
        n = BAD.replace(n, "_").trim().trim('.', ' ')
        if (n.isEmpty()) n = fallback
        val dot = n.lastIndexOf('.')
        var base = if (dot > 0) n.substring(0, dot) else n
        var ext = if (dot > 0) n.substring(dot) else ""
        if (ext.length > MAX_EXT + 1) ext = ext.take(MAX_EXT + 1)
        if (base.length > MAX_BASE) base = base.take(MAX_BASE)
        return (base + ext).ifEmpty { fallback }
    }

    /**
     * A file in [dir] named after [raw] that does not exist yet. The result is always directly inside [dir]
     * (checked on the canonical path), so no input can place a file elsewhere.
     */
    fun uniqueTarget(dir: File, raw: String?, fallback: String = "file"): File {
        dir.mkdirs()
        val clean = sanitize(raw, fallback)
        var candidate = File(dir, clean)
        if (candidate.exists()) {
            val dot = clean.lastIndexOf('.')
            val base = if (dot > 0) clean.substring(0, dot) else clean
            val ext = if (dot > 0) clean.substring(dot) else ""
            var tries = 0
            do {
                val tag = java.lang.Long.toString(random.nextLong() and 0xFFFFFFL, 36).padStart(5, '0')
                candidate = File(dir, "${base}_$tag$ext")
                tries++
            } while (candidate.exists() && tries < 50)
        }
        val root = dir.canonicalPath + File.separator
        require(candidate.canonicalPath.startsWith(root)) { "Unsafe file name" }
        return candidate
    }
}

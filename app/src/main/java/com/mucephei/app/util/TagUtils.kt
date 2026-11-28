package com.mucephei.app.util

/** Lower-case, no leading '#', spaces become '-', max 24 chars. Returns null if nothing is left. */
fun normalizeTag(raw: String): String? {
    val cleaned = raw.trim()
        .trimStart('#')
        .lowercase()
        .replace(Regex("\\s+"), "-")
        .filter { it.isLetterOrDigit() || it == '-' || it == '_' }
        .trim('-')
        .take(24)
    return cleaned.ifEmpty { null }
}

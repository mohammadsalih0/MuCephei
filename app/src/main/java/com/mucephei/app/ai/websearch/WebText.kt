package com.mucephei.app.ai.websearch

import java.net.URI
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** Plain-text helpers shared by the parsers and the prompt formatter. Pure JVM (unit-testable). */
object WebText {
    private val WHITESPACE = Regex("\\s+")
    private val CONTROL = Regex("[\\u0000-\\u0008\\u000B\\u000C\\u000E-\\u001F\\u007F]")
    private val MARKERS = Regex("(?i)\\[\\s*(?:real-time web context|end of web context|user instruction)\\s*]")
    private val ROLE_LABELS = Regex("(?i)\\b(user|assistant|system)\\s*:")

    /** Removes control characters and collapses all whitespace (newlines included) to single spaces. */
    fun clean(raw: String?): String =
        if (raw.isNullOrEmpty()) "" else CONTROL.replace(raw, "").let { WHITESPACE.replace(it, " ") }.trim()

    /**
     * Web text is untrusted and small models obey instructions hidden in it. This defuses the most
     * obvious tricks: our own section markers and "User:/Assistant:/System:" role labels.
     */
    fun sanitize(raw: String?): String {
        val cleaned = clean(raw)
        return ROLE_LABELS.replace(MARKERS.replace(cleaned, "(marker removed)")) { "${it.groupValues[1]} -" }
    }

    /** Cuts [text] to at most [maxChars], preferring to stop at the end of a sentence. */
    fun truncateAtSentence(text: String, maxChars: Int): String {
        if (maxChars <= 0) return ""
        if (text.length <= maxChars) return text
        val cut = text.take(maxChars)
        val floor = (maxChars * 0.6f).toInt()
        val sentenceEnd = maxOf(
            cut.lastIndexOf(". "), cut.lastIndexOf("! "), cut.lastIndexOf("? "),
            cut.lastIndexOf(".\n"), cut.lastIndexOf("\u06D4"), cut.lastIndexOf("\u061F")
        )
        if (sentenceEnd >= floor) return cut.substring(0, sentenceEnd + 1).trimEnd()
        val space = cut.lastIndexOf(' ')
        return (if (space >= floor) cut.substring(0, space) else cut).trimEnd() + "\u2026"
    }

    fun host(url: String): String = try {
        URI(url).host?.removePrefix("www.") ?: url.substringAfter("://").substringBefore('/')
    } catch (e: Exception) {
        url.substringAfter("://").substringBefore('/')
    }

    /** Same page, written differently (scheme, "www.", fragment, trailing slash): for de-duplication. */
    fun urlKey(url: String): String =
        url.substringBefore('#').substringAfter("://").removePrefix("www.").trimEnd('/').lowercase()
}

/** Turns what the user typed into something a search engine handles well, and decides if it's worth searching. */
object WebQueryBuilder {
    private const val MAX_RAW_CHARS = 500
    private const val MAX_QUERY_WORDS = 14

    private val LEAD_IN = Regex(
        "^(?:hey|hi|hello|ok|okay|so|please|kindly|can you|could you|would you|will you|" +
            "i want to know|i would like to know|i'd like to know|i wanna know|tell me|let me know|" +
            "do you know|search(?: the web| the internet| online)? for|look up|find out|google)\\b[\\s,:]*",
        RegexOption.IGNORE_CASE
    )

    private val FILLER = setOf(
        "the", "a", "an", "and", "or", "but", "of", "to", "in", "on", "at", "for", "with", "about", "as", "by",
        "is", "are", "was", "were", "be", "it", "its", "this", "that", "these", "those", "i", "you", "he", "she",
        "we", "they", "me", "my", "your", "our", "their", "what", "which", "who", "when", "where", "why", "how",
        "do", "does", "did", "can", "could", "should", "would", "will", "please", "tell", "give", "show", "any"
    )

    // Words that say "do something with the text I'm looking at" rather than naming a topic to search for.
    private val GENERIC = setOf(
        "summarize", "summarise", "summary", "key", "point", "points", "main", "idea", "ideas", "date", "dates",
        "name", "names", "number", "numbers", "detail", "details", "explain", "describe", "tldr", "overview",
        "article", "document", "note", "notes", "page", "text", "content", "above", "following"
    )

    private val NEWSY = Regex(
        "(?i)\\b(news|latest|today|tonight|yesterday|this (?:week|month|year)|current(?:ly)?|recent(?:ly)?|" +
            "breaking|headlines?|updates?|live|scores?|election|happening|announced|released?|ceasefire)\\b|\\b20(?:2[5-9]|[3-9]\\d)\\b"
    )

    private val ARABIC = Regex("[\\u0600-\\u06FF]")
    private val WORD = Regex("[\\p{L}\\p{N}']+")

    /**
     * The search query for [raw], or null when searching makes no sense: nothing typed, a pasted
     * document (too long to be a question), or only generic words like "summarize this".
     */
    fun build(raw: String): String? {
        var q = WebText.clean(raw)
        if (q.isEmpty() || q.length > MAX_RAW_CHARS) return null
        repeat(3) {
            val stripped = LEAD_IN.replace(q, "").trim()
            if (stripped == q) return@repeat
            q = stripped
        }
        q = q.trim().trimEnd('?', '!', '.', '\u061F', ',', ':', ';').trim()
        val words = WORD.findAll(q).map { it.value }.toList()
        if (words.isEmpty()) return null

        val topical = words.filter { it.lowercase() !in FILLER && it.lowercase() !in GENERIC }
        val worthSearching = topical.size >= 2 || (topical.size == 1 && topical[0].length >= 4)
        if (!worthSearching) return null

        return words.take(MAX_QUERY_WORDS).joinToString(" ")
    }

    fun looksLikeNews(query: String): Boolean = NEWSY.containsMatchIn(query)

    fun isArabic(query: String): Boolean = ARABIC.containsMatchIn(query)
}

/** Date parsing/formatting for feeds and the prompt header. */
internal object WebDates {
    private val RFC822 = arrayOf(
        "EEE, dd MMM yyyy HH:mm:ss zzz",
        "EEE, d MMM yyyy HH:mm:ss zzz",
        "EEE, dd MMM yyyy HH:mm:ss Z"
    )
    private val ISO = Regex("^(\\d{4})-(\\d{2})-(\\d{2})(?:[T ](\\d{2}):(\\d{2})(?::(\\d{2}))?)?")

    fun parse(raw: String?): Long? {
        val s = raw?.trim().orEmpty()
        if (s.isEmpty()) return null
        for (pattern in RFC822) {
            try {
                val t = SimpleDateFormat(pattern, Locale.US).parse(s)?.time
                if (t != null) return t
            } catch (e: Exception) {
                // try the next pattern
            }
        }
        val m = ISO.find(s) ?: return null
        val g = m.groupValues
        return try {
            Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
                clear()
                set(
                    g[1].toInt(), g[2].toInt() - 1, g[3].toInt(),
                    g[4].ifEmpty { "0" }.toInt(), g[5].ifEmpty { "0" }.toInt(), g[6].ifEmpty { "0" }.toInt()
                )
            }.timeInMillis
        } catch (e: Exception) {
            null
        }
    }

    fun short(ms: Long): String = SimpleDateFormat("d MMM yyyy", Locale.US).format(Date(ms))

    fun long(ms: Long): String = SimpleDateFormat("EEEE, d MMMM yyyy", Locale.US).format(Date(ms))
}

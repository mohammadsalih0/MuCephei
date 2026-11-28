package com.mucephei.app.ai

import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.min

/** A passage chosen from a document because it relates to the question. */
data class AskPassage(val docTitle: String, val text: String, val score: Float)

data class RetrievedContext(
    /** The passages, in reading order. */
    val passages: List<AskPassage>,
    /** Ready to paste into the model prompt (titles + passages). */
    val promptText: String,
    /** True when nothing matched the keywords and a spread of the text was used instead. */
    val usedFallback: Boolean
)

/**
 * Picks the parts of a note or web page that matter for a question, so only those are sent to the
 * model (small models have small context windows).
 *
 * Sentences are scored, but what is returned are passages: the paragraph around each strong hit,
 * grown to a readable size and labelled with its section heading, so a question never ends up with
 * one or two stray lines. Headings written as "## Title" in the text mark sections; a question that
 * matches a heading favours that section.
 *
 * Matching is by meaning-ish words, not exact strings:
 *   - stop words are dropped ("what is the ..."), the rest are the question's keywords
 *   - a keyword matches a word if they are equal, share a stem ("running" ~ "run"), share a long
 *     prefix ("compute" ~ "computer"), or are one or two letters apart ("colour" ~ "color")
 *   - rare keywords count more than common ones, and keywords that appear close together earn a bonus
 *
 * When the question has no usable keywords (for example "summarize this") or nothing matches, an
 * even spread of sentences across the text is used so the model still sees the whole picture.
 */
object ContextRetriever {

    private val STOP_WORDS = setOf(
        "the", "a", "an", "and", "or", "but", "if", "then", "of", "to", "in", "on", "at", "for", "with",
        "about", "as", "by", "is", "are", "was", "were", "be", "been", "being", "it", "its", "this", "that",
        "these", "those", "i", "you", "he", "she", "we", "they", "me", "my", "your", "our", "their", "what",
        "which", "who", "whom", "when", "where", "why", "how", "do", "does", "did", "can", "could", "should",
        "would", "will", "shall", "may", "might", "must", "not", "no", "yes", "from", "into", "than", "so",
        "such", "there", "here", "tell", "explain", "give", "show", "please", "page", "text", "say", "says",
        "said", "mention", "mentioned", "any", "some", "all", "also", "just", "more", "most", "very",
        "في", "من", "على", "إلى", "عن", "ما", "ماذا", "هل", "هذا", "هذه", "التي", "الذي", "كيف", "لماذا",
        "متى", "أين", "كان", "هو", "هي", "مع", "أو", "و"
    )

    private val WORD = Regex("[\\p{L}\\p{N}]+")
    // A sentence ends at . ! ? … followed by a space and something that is not a lower-case letter, except after
    // common abbreviations and single initials ("Dr. Smith", "U.S. Army").
    private val SENTENCE_BREAK: Regex = try {
        Regex("(?<=[.!?؟…])(?<!\\b(?:Mr|Mrs|Ms|Dr|St|vs|Jr|Sr|Prof|Inc|Ltd|Fig|No|etc)\\.)(?<!\\b\\p{Lu}\\.)\\s+(?=[^\\p{Ll}\\s]|\\z)")
    } catch (e: Exception) {
        Regex("(?<=[.!?؟…])\\s+")
    }
    private val COMMA_BREAK = Regex("(?<=[,;:])\\s+")
    private val HEADING = Regex("#{1,6}\\s+(.+)")
    private const val MAX_DOC_CHARS = 150_000
    private const val MIN_PASSAGE = 320
    private const val MAX_PASSAGE = 950
    private const val HARD_WRAP = 700

    /**
     * Questions about the text as a whole ("summarize this", "what are the action items?", "what is unclear?").
     * Their words are not in the text, so a keyword search finds nothing: that says nothing about whether the text
     * can answer them. They are answered from an even spread of the whole text.
     */
    private val WHOLE_TEXT = Regex(
        "(?i)(summar|\\brecap|overview|\\bgist\\b|tl;?dr|\\boutline|highlights?\\b|takeaways?\\b|" +
            "key\\s+(points?|ideas?|facts?|takeaways?|details?)|main\\s+(points?|ideas?|claims?|arguments?|messages?|topics?|themes?)|" +
            "conclusions?\\b|action\\s+items?|to-?dos?\\b|next\\s+steps|unclear|\\bmissing\\b|\\bgaps?\\b|pros\\s+and\\s+cons|" +
            "what('s|\\s+is|\\s+are)?\\s+(this|these|the)\\s+(page|article|note|notes|text|document|post|story)|" +
            "about\\s+(this|the)\\s+(page|article|note|notes|text|document|post|story)|" +
            "(tell|explain|describe|simplify|translate|rewrite|proofread|review|critique)\\s+(me\\s+)?(this|it|the\\s+(page|article|note|text))|" +
            "(dates|names|numbers),?\\s+(names|numbers|or|and)|author.s\\s+(main|claim|point|view)|" +
            "لخص|ملخص|تلخيص|الفكرة الرئيسية|أهم النقاط|النقاط الرئيسية|عن ماذا)"
    )

    fun isWholeTextQuestion(question: String): Boolean = WHOLE_TEXT.containsMatchIn(question)

    /** True when the question names what the text itself is about (a word of the title): the text is the place to look. */
    fun mentionsTitle(question: String, titles: List<String>): Boolean {
        val q = keywords(question).toSet()
        if (q.isEmpty()) return false
        return titles.any { t -> keywords(t).any { it.length >= 4 && it in q } }
    }

    fun keywords(question: String): List<String> =
        WORD.findAll(question.lowercase()).map { it.value }
            .filter { it.length >= 2 && it !in STOP_WORDS }
            .map { stem(it) }
            .distinct()
            .toList()

    private fun stem(word: String): String {
        var w = word
        if (w.length > 4 && w.startsWith("ال")) w = w.removePrefix("ال")
        if (w.length > 6 && w.endsWith("ing")) w = w.dropLast(3)
        else if (w.length > 5 && w.endsWith("edly")) w = w.dropLast(4)
        else if (w.length > 5 && w.endsWith("ies")) w = w.dropLast(3) + "y"
        else if (w.length > 4 && w.endsWith("es")) w = w.dropLast(2)
        else if (w.length > 4 && w.endsWith("ed")) w = w.dropLast(2)
        else if (w.length > 4 && w.endsWith("ly")) w = w.dropLast(2)
        else if (w.length > 3 && w.endsWith("s") && !w.endsWith("ss")) w = w.dropLast(1)
        return w
    }

    /** 0..1: how well [word] (already stemmed) stands in for [keyword]. */
    private fun similarity(keyword: String, word: String): Float {
        if (keyword == word) return 1f
        val shorter = min(keyword.length, word.length)
        if (shorter >= 4 && (keyword.startsWith(word) || word.startsWith(keyword))) return 0.85f
        if (shorter >= 4) {
            var p = 0
            while (p < shorter && keyword[p] == word[p]) p++
            if (p >= 4 && p >= (0.7f * shorter)) return 0.7f
        }
        val longer = maxOf(keyword.length, word.length)
        if (longer >= 5 && abs(keyword.length - word.length) <= 2) {
            val limit = if (longer >= 8) 2 else 1
            if (editDistanceAtMost(keyword, word, limit)) return 0.6f
        }
        return 0f
    }

    private fun editDistanceAtMost(a: String, b: String, limit: Int): Boolean {
        if (abs(a.length - b.length) > limit) return false
        var prev = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val cur = IntArray(b.length + 1)
            cur[0] = i
            var rowMin = cur[0]
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + cost)
                rowMin = min(rowMin, cur[j])
            }
            if (rowMin > limit) return false
            prev = cur
        }
        return prev[b.length] <= limit
    }

    /** One sentence (or a cut piece of a very long one), with where it sits in the document. */
    private class Piece(
        val doc: Int,
        val heading: String,
        val text: String,
        val stems: List<String>,
        /** First piece of a line / paragraph. */
        val paraStart: Boolean
    )

    private fun stems(t: String) = WORD.findAll(t.lowercase()).map { stem(it.value) }.toList()

    private fun hardWrap(t: String, max: Int): List<String> {
        if (t.length <= max) return listOf(t)
        val out = ArrayList<String>()
        var rest = t
        while (rest.length > max) {
            var cut = rest.lastIndexOf(' ', max)
            if (cut < max / 2) cut = max
            out.add(rest.substring(0, cut).trim())
            rest = rest.substring(cut).trim()
        }
        if (rest.isNotEmpty()) out.add(rest)
        return out
    }

    private fun split(docIndex: Int, raw: String): List<Piece> {
        val text = if (raw.length > MAX_DOC_CHARS) raw.take(MAX_DOC_CHARS) else raw
        val out = ArrayList<Piece>()
        var heading = ""
        for (line in text.split('\n')) {
            val l = line.trim()
            if (l.isEmpty()) continue
            val h = HEADING.matchEntire(l)
            if (h != null) {
                heading = h.groupValues[1].trim()
                continue
            }
            var first = true
            for (sentence in l.split(SENTENCE_BREAK)) {
                val s = sentence.trim()
                if (s.isEmpty()) continue
                // Very long "sentences" (lists, tables) are cut at commas / semicolons.
                val parts = if (s.length > 360) s.split(COMMA_BREAK).chunked(3).map { it.joinToString(" ") } else listOf(s)
                for (p in parts) for (t in hardWrap(p.trim(), HARD_WRAP)) {
                    if (t.length < 3) continue
                    out.add(Piece(docIndex, heading, t, stems(t), first))
                    first = false
                }
            }
        }
        return out
    }

    private fun lengthOf(all: List<Piece>, r: IntRange): Int {
        var n = 0
        for (i in r) n += all[i].text.length + 1
        return n - 1
    }

    private fun textOf(all: List<Piece>, r: IntRange): String = buildString {
        for (i in r) {
            if (i > r.first) append(if (all[i].paraStart) "\n" else " ")
            append(all[i].text)
        }
    }

    /**
     * The passage around piece [hit]: grown over its neighbours (same document and section, not already used)
     * until it is at least [minLen] characters, then completed to paragraph boundaries as far as [maxLen] allows.
     */
    private fun window(all: List<Piece>, hit: Int, minLen: Int, maxLen: Int, covered: BooleanArray): IntRange {
        val doc = all[hit].doc
        val heading = all[hit].heading
        fun canTake(i: Int) = i in all.indices && !covered[i] && all[i].doc == doc && all[i].heading == heading
        var lo = hit
        var hi = hit
        var len = all[hit].text.length
        var preferNext = true
        while (len < minLen) {
            val n = hi + 1
            val p = lo - 1
            val canNext = canTake(n) && len + all[n].text.length + 1 <= maxLen
            val canPrev = canTake(p) && len + all[p].text.length + 1 <= maxLen
            if (!canNext && !canPrev) break
            if (canNext && (preferNext || !canPrev)) { hi = n; len += all[n].text.length + 1 }
            else { lo = p; len += all[p].text.length + 1 }
            preferNext = !preferNext
        }
        while (canTake(hi + 1) && !all[hi + 1].paraStart && len + all[hi + 1].text.length + 1 <= maxLen) {
            hi++; len += all[hi].text.length + 1
        }
        while (!all[lo].paraStart && canTake(lo - 1) && len + all[lo - 1].text.length + 1 <= maxLen) {
            lo--; len += all[lo].text.length + 1
        }
        return lo..hi
    }

    fun retrieve(
        question: String,
        docs: List<Pair<String, String>>,
        focus: String? = null,
        budgetChars: Int = 2200,
        maxPassages: Int = 10
    ): RetrievedContext {
        val all = ArrayList<Piece>()
        docs.forEachIndexed { i, (_, body) -> all += split(i, body) }
        val kws = keywords(question)
        val minLen = min(MIN_PASSAGE, budgetChars / 3)
        val covered = BooleanArray(all.size)
        val windows = ArrayList<IntRange>()
        var usedFallback = false
        var used = 0

        if (kws.isNotEmpty() && all.isNotEmpty()) {
            // Document frequency of each keyword: rarer keywords weigh more.
            val best = Array(all.size) { FloatArray(kws.size) }
            val df = IntArray(kws.size)
            all.forEachIndexed { si, s ->
                kws.forEachIndexed { ki, k ->
                    var b = 0f
                    for (w in s.stems) {
                        val sim = similarity(k, w)
                        if (sim > b) b = sim
                        if (b == 1f) break
                    }
                    best[si][ki] = b
                    if (b >= 0.6f) df[ki]++
                }
            }
            val n = all.size.toFloat()
            val idf = FloatArray(kws.size) { ln(1f + n / (1f + df[it])) }

            // A question that names a section ("the history", "early life") favours that whole section.
            val headingBonus = HashMap<String, Float>()
            fun bonusFor(h: String): Float = if (h.isBlank()) 0f else headingBonus.getOrPut(h) {
                val hs = stems(h)
                var b = 0f
                kws.forEachIndexed { ki, k ->
                    var m = 0f
                    for (w in hs) m = maxOf(m, similarity(k, w))
                    if (m >= 0.6f) b += m * idf[ki]
                }
                0.5f * b
            }

            val score = FloatArray(all.size)
            all.forEachIndexed { si, s ->
                var sc = 0f
                for (ki in kws.indices) sc += best[si][ki] * idf[ki]
                // Keywords appearing together in one sentence earn a bonus.
                val matched = kws.indices.count { best[si][it] >= 0.6f }
                if (matched >= 2) sc *= 1f + 0.25f * (matched - 1)
                sc /= (1f + 0.15f * ln(1f + s.stems.size))
                score[si] = sc + bonusFor(s.heading)
            }
            val order = all.indices.filter { score[it] > 0f }.sortedByDescending { score[it] }

            if (order.isNotEmpty()) {
                val top = score[order.first()]
                // Passages are taken strongest first. Weak hits (under 30% of the best) are only used to fill
                // the budget up to a share of it, so a narrow question still comes with enough surrounding text.
                val floor = budgetChars * 0.45f
                for (idx in order) {
                    if (windows.size >= maxPassages) break
                    if (covered[idx]) continue
                    if (score[idx] < top * 0.30f && used >= floor) break
                    val remaining = budgetChars - used
                    if (remaining < 120) break
                    val maxLen = min(MAX_PASSAGE, remaining)
                    val w = window(all, idx, min(minLen, maxLen), maxLen, covered)
                    val len = lengthOf(all, w)
                    if (len > remaining) continue
                    for (i in w) covered[i] = true
                    windows += w
                    used += len + 1
                }
            }
        }

        if (windows.isEmpty() && all.isNotEmpty()) {
            usedFallback = true
            // Even spread across everything, opening first: good for "summarize" style questions.
            val total = lengthOf(all, all.indices) + 1
            if (total <= budgetChars) {
                for (i in all.indices) windows += i..i
            } else {
                val target = min(MAX_PASSAGE, maxOf(minLen, 450))
                val slots = maxOf(2, budgetChars / target)
                for (k in 0 until slots) {
                    val pos = (k * all.size.toFloat() / slots).toInt().coerceIn(0, all.size - 1)
                    if (covered[pos]) continue
                    val remaining = budgetChars - used
                    if (remaining < 120) break
                    val maxLen = min(MAX_PASSAGE, remaining)
                    val w = window(all, pos, min(target, maxLen), maxLen, covered)
                    val len = lengthOf(all, w)
                    if (len > remaining) continue
                    for (i in w) covered[i] = true
                    windows += w
                    used += len + 1
                }
            }
        }

        // Reading order; neighbouring windows of the same section become one passage.
        val merged = ArrayList<IntRange>()
        for (w in windows.sortedBy { it.first }) {
            val last = merged.lastOrNull()
            if (last != null && w.first == last.last + 1 &&
                all[w.first].doc == all[last.first].doc && all[w.first].heading == all[last.first].heading
            ) merged[merged.size - 1] = last.first..w.last
            else merged += w
        }
        val passages = merged.map { AskPassage(docs[all[it.first].doc].first, textOf(all, it), 0f) }

        val sb = StringBuilder()
        if (!focus.isNullOrBlank()) {
            sb.append("Selected text:\n").append(focus.trim().take(700)).append("\n\n")
        }
        var lastDoc = -1
        for (r in merged) {
            val first = all[r.first]
            if (first.doc != lastDoc) {
                if (sb.isNotEmpty()) sb.append("\n")
                sb.append("[").append(docs[first.doc].first.ifBlank { "Untitled" }).append("]\n")
                lastDoc = first.doc
            }
            sb.append("- ")
            if (first.heading.isNotBlank()) sb.append("(").append(first.heading).append(") ")
            sb.append(textOf(all, r)).append("\n")
        }
        return RetrievedContext(passages, sb.toString().trim(), usedFallback)
    }
}

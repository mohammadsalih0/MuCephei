package com.mucephei.app.ui.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.em

/** True when [text] uses Markdown beyond plain sentences, so a rendered preview is worth it. */
private val MARKDOWN_HINT = Regex("""(?m)^\s{0,3}(#{1,6}\s|[-*+]\s|>\s|\d+\.\s|```)|\*\*|__|`[^`\n]+`|~~|\[[^\]\n]+]\([^)\s]+\)""")

fun looksLikeMarkdown(text: String): Boolean = MARKDOWN_HINT.containsMatchIn(text)

/**
 * Whether the Markdown marker symbols (**, #, `, [](), ...) are shown while editing a note. Off by default, so
 * formatted text looks formatted; the choice is saved and applies to every note (Note menu > Show markdown symbols).
 */
object MarkdownSymbols {
    var show by androidx.compose.runtime.mutableStateOf(false)
        private set

    private fun prefs(context: android.content.Context) =
        context.getSharedPreferences("markdown_editing", android.content.Context.MODE_PRIVATE)

    fun load(context: android.content.Context) { show = prefs(context).getBoolean("show_symbols", false) }

    fun set(context: android.content.Context, on: Boolean) {
        prefs(context).edit().putBoolean("show_symbols", on).apply()
        show = on
    }
}

// Compiled once; building these per line / per call was a major cost on every keystroke.
private val HEADING_RE = Regex("^(#{1,3})(\\s+)(.*)$")
private val BULLET_RE = Regex("^(\\s*)([-*+]|\\d+\\.)(\\s)")
private val CHECKLIST_RE = Regex("^\\s*[-*+]\\s\\[[ xX]]")
private val BOLD_STAR_RE = Regex("\\*\\*(?=\\S)(.+?)(?<=\\S)\\*\\*")
private val BOLD_UNDER_RE = Regex("__(?=\\S)(.+?)(?<=\\S)__")
private val ITALIC_STAR_RE = Regex("(?<![*\\w])\\*(?![*\\s])(.+?)(?<![*\\s])\\*(?![*\\w])")
private val ITALIC_UNDER_RE = Regex("(?<![_\\w])_(?![_\\s])(.+?)(?<![_\\s])_(?![_\\w])")
private val STRIKE_RE = Regex("~~(?=\\S)(.+?)(?<=\\S)~~")
private val CODE_RE = Regex("`([^`\\n]+)`")
private val LINK_RE = Regex("\\[([^\\]\\n]+)]\\(([^)\\s]+)\\)")

/**
 * Styles Markdown while it is being typed. With [showSymbols] the marker symbols stay visible (dimmed), so the
 * text under the cursor is exactly what is stored. Without it the markers of inline styles, headings and links are
 * left out of the picture (the stored text is untouched) and the cursor is mapped around them.
 * It wraps [inner] (the checklist transformation) and maps its spans through that one's offsets.
 *
 * The last result is cached per text, because Compose and the checklist tap handler ask for the same text repeatedly.
 */
class MarkdownStyledTransformation(
    private val inner: VisualTransformation,
    private val accent: Color,
    private val dim: Color,
    private val codeBg: Color,
    private val showSymbols: Boolean = true
) : VisualTransformation {

    private class Span(val start: Int, val end: Int, val style: SpanStyle)
    /** A run of marker characters that can be hidden; [closing] markers sit after the text they style. */
    private class Hide(val start: Int, val end: Int, val closing: Boolean)
    private class Cut(val a: Int, val b: Int, val closing: Boolean)

    private var cachedSrc: String? = null
    private var cachedResult: TransformedText? = null

    override fun filter(text: AnnotatedString): TransformedText {
        val src = text.text
        val hit = cachedResult
        if (hit != null && src == cachedSrc) return hit
        val result = compute(text)
        cachedSrc = src
        cachedResult = result
        return result
    }

    private fun compute(text: AnnotatedString): TransformedText {
        val base = inner.filter(text)
        val src = text.text
        if (src.isEmpty() || !looksLikeMarkdown(src)) return base

        val spans = ArrayList<Span>()
        val hidden = ArrayList<Hide>()
        val markerStyle = SpanStyle(color = dim)

        // Line-level: headings, quotes, bullets, numbers, code fences.
        var offset = 0
        var inFence = false
        for (line in src.split('\n')) {
            val lineStart = offset
            val lineEnd = offset + line.length
            offset = lineEnd + 1
            if (line.trimStart().startsWith("```")) {
                spans.add(Span(lineStart, lineEnd, SpanStyle(fontFamily = FontFamily.Monospace, color = dim)))
                inFence = !inFence
                continue
            }
            if (inFence) {
                spans.add(Span(lineStart, lineEnd, SpanStyle(fontFamily = FontFamily.Monospace, background = codeBg)))
                continue
            }
            val first = line.firstOrNull() ?: continue
            if (first == '#') {
                val heading = HEADING_RE.find(line)
                if (heading != null) {
                    val level = heading.groupValues[1].length
                    val size = when (level) { 1 -> 1.35f; 2 -> 1.2f; else -> 1.08f }
                    val markerLen = heading.groupValues[1].length + heading.groupValues[2].length
                    spans.add(Span(lineStart, lineStart + markerLen, markerStyle))
                    spans.add(Span(lineStart + markerLen, lineEnd, SpanStyle(fontSize = size.em, fontWeight = FontWeight.Bold)))
                    if (heading.groupValues[3].isNotEmpty()) hidden.add(Hide(lineStart, lineStart + markerLen, false))
                    continue
                }
            }
            if (first == '>') {
                spans.add(Span(lineStart, lineStart + 1, SpanStyle(color = accent)))
                spans.add(Span(lineStart + 1, lineEnd, SpanStyle(fontStyle = FontStyle.Italic, color = dim.copy(alpha = 0.95f))))
                continue
            }
            val bullet = BULLET_RE.find(line)
            if (bullet != null && !CHECKLIST_RE.containsMatchIn(line)) {
                val s = lineStart + bullet.groupValues[1].length
                spans.add(Span(s, s + bullet.groupValues[2].length, SpanStyle(color = accent, fontWeight = FontWeight.Bold)))
            }
        }

        // Inline styles.
        fun inline(regex: Regex, markerLen: Int, style: SpanStyle) {
            regex.findAll(src).forEach { m ->
                val s = m.range.first
                val e = m.range.last + 1
                if (e - s <= markerLen * 2) return@forEach
                spans.add(Span(s, s + markerLen, markerStyle))
                spans.add(Span(s + markerLen, e - markerLen, style))
                spans.add(Span(e - markerLen, e, markerStyle))
                hidden.add(Hide(s, s + markerLen, false))
                hidden.add(Hide(e - markerLen, e, true))
            }
        }
        inline(BOLD_STAR_RE, 2, SpanStyle(fontWeight = FontWeight.Bold))
        inline(BOLD_UNDER_RE, 2, SpanStyle(fontWeight = FontWeight.Bold))
        inline(ITALIC_STAR_RE, 1, SpanStyle(fontStyle = FontStyle.Italic))
        inline(ITALIC_UNDER_RE, 1, SpanStyle(fontStyle = FontStyle.Italic))
        inline(STRIKE_RE, 2, SpanStyle(textDecoration = TextDecoration.LineThrough))
        inline(CODE_RE, 1, SpanStyle(fontFamily = FontFamily.Monospace, background = codeBg))
        LINK_RE.findAll(src).forEach { m ->
            val s = m.range.first
            val labelEnd = s + 1 + m.groupValues[1].length
            spans.add(Span(s, s + 1, markerStyle))
            spans.add(Span(s + 1, labelEnd, SpanStyle(color = accent, textDecoration = TextDecoration.Underline)))
            spans.add(Span(labelEnd, m.range.last + 1, markerStyle))
            hidden.add(Hide(s, s + 1, false))
            hidden.add(Hide(labelEnd, m.range.last + 1, true))
        }

        val mapping = base.offsetMapping
        val baseText = base.text
        val max = baseText.length
        fun toInner(o: Int) = mapping.originalToTransformed(o.coerceIn(0, src.length)).coerceIn(0, max)

        if (showSymbols || hidden.isEmpty()) {
            val builder = AnnotatedString.Builder(baseText)
            for (sp in spans) {
                val a = toInner(sp.start)
                val b = toInner(sp.end)
                if (b > a) builder.addStyle(sp.style, a, b)
            }
            return TransformedText(builder.toAnnotatedString(), mapping)
        }

        // Hide the markers: work out which stretches of the (checklist-transformed) text to drop.
        val sorted = hidden
            .map { Cut(toInner(it.start), toInner(it.end), it.closing) }
            .filter { it.b > it.a }
            .sortedBy { it.a }
        val cuts = ArrayList<Cut>()
        for (c in sorted) {
            val last = cuts.lastOrNull()
            if (last != null && c.a < last.b) { if (c.b > last.b) cuts[cuts.lastIndex] = Cut(last.a, c.b, last.closing) } else cuts.add(c)
        }
        if (cuts.isEmpty()) {
            val builder = AnnotatedString.Builder(baseText)
            for (sp in spans) {
                val a = toInner(sp.start)
                val b = toInner(sp.end)
                if (b > a) builder.addStyle(sp.style, a, b)
            }
            return TransformedText(builder.toAnnotatedString(), mapping)
        }

        val n = cuts.size
        val ca = IntArray(n) { cuts[it].a }
        val cb = IntArray(n) { cuts[it].b }
        val closing = BooleanArray(n) { cuts[it].closing }
        // removed[k] = total characters removed by the first k cuts.
        val removed = IntArray(n + 1)
        for (k in 0 until n) removed[k + 1] = removed[k] + (cb[k] - ca[k])

        // Inner (checklist-transformed) offset -> final offset.
        fun innerToFinal(i: Int): Int {
            var lo = 0
            var hi = n // number of cuts with a < i
            while (lo < hi) { val mid = (lo + hi) ushr 1; if (ca[mid] < i) lo = mid + 1 else hi = mid }
            val k = lo
            if (k == 0) return i
            val overshoot = maxOf(0, cb[k - 1] - i)
            return i - (removed[k] - overshoot)
        }
        // Final offset -> inner offset. On the edge of a hidden run the cursor goes before an opening marker and
        // after a closing one, so typing before a styled word stays plain and typing after it carries on plain.
        fun finalToInner(f: Int): Int {
            // First cut whose final start position (ca - removed before it) is >= f.
            var lo = 0
            var hi = n
            while (lo < hi) { val mid = (lo + hi) ushr 1; if (ca[mid] - removed[mid] < f) lo = mid + 1 else hi = mid }
            var k = lo
            while (k < n && ca[k] - removed[k] == f && closing[k]) k++
            return (f + removed[k]).coerceAtMost(max)
        }

        // Build the final text in one pass over the plain characters, then re-map every span onto it.
        val sb = StringBuilder(max - removed[n])
        var pos = 0
        for (k in 0 until n) { if (ca[k] > pos) sb.append(baseText.text, pos, ca[k]); pos = cb[k] }
        if (pos < max) sb.append(baseText.text, pos, max)
        val out = AnnotatedString.Builder(sb.toString())
        for (r in baseText.spanStyles) {
            val a = innerToFinal(r.start); val b = innerToFinal(r.end)
            if (b > a) out.addStyle(r.item, a, b)
        }
        for (r in baseText.paragraphStyles) {
            val a = innerToFinal(r.start); val b = innerToFinal(r.end)
            if (b > a) out.addStyle(r.item, a, b)
        }
        for (sp in spans) {
            val a = innerToFinal(toInner(sp.start)); val b = innerToFinal(toInner(sp.end))
            if (b > a) out.addStyle(sp.style, a, b)
        }
        val finalText = out.toAnnotatedString()

        val shown = object : OffsetMapping {
            override fun originalToTransformed(offset: Int): Int =
                innerToFinal(mapping.originalToTransformed(offset)).coerceIn(0, finalText.length)
            override fun transformedToOriginal(offset: Int): Int =
                mapping.transformedToOriginal(finalToInner(offset.coerceIn(0, finalText.length)))
        }
        return TransformedText(finalText, shown)
    }
}

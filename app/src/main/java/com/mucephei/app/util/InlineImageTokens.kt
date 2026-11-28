package com.mucephei.app.util

/**
 * Images placed inside a note's text. An inline image is one whole line of [Note.bodyText]:
 *
 *     ![](mucephei-media:<media id>)
 *
 * The id points at an item of the note's media list, so the file is still a normal attachment (it also
 * shows in the gallery). Because it is plain text, sync, backup and search need no changes.
 */
const val INLINE_IMAGE_MARK = "mucephei-media:"

private val TOKEN_LINE = Regex("^!\\[[^\\]\\n]*]\\(mucephei-media:([A-Za-z0-9\\-]+)\\)$")

fun inlineImageToken(mediaId: String) = "![]($INLINE_IMAGE_MARK$mediaId)"

/** The media id when [line] is exactly an inline-image line, else null. */
fun inlineImageId(line: String): String? = TOKEN_LINE.find(line.trim())?.groupValues?.get(1)

fun hasInlineImages(text: String) = text.contains(INLINE_IMAGE_MARK) && text.lineSequence().any { inlineImageId(it) != null }

/** [text] without its inline-image lines: for previews, search and anything sent to an AI model. */
fun stripInlineImageTokens(text: String): String =
    if (!text.contains(INLINE_IMAGE_MARK)) text
    else text.lines().filterNot { inlineImageId(it) != null }.joinToString("\n").trim('\n')

/** A run of text, or one image line, inside the body. Ranges are [start, end) in the full body text. */
sealed interface BodySegment {
    val start: Int
    val end: Int

    data class Text(override val start: Int, override val end: Int) : BodySegment
    data class Image(val mediaId: String, override val start: Int, override val end: Int) : BodySegment
}

/**
 * Splits the body around inline-image lines. Between two neighbouring segments there is exactly one
 * '\n' that belongs to neither, so replacing a segment's range never disturbs the others.
 */
fun splitBodySegments(text: String): List<BodySegment> {
    val out = ArrayList<BodySegment>()
    var pos = 0
    var textStart = -1
    while (true) {
        val nl = text.indexOf('\n', pos)
        val lineEnd = if (nl < 0) text.length else nl
        val id = inlineImageId(text.substring(pos, lineEnd))
        if (id != null) {
            if (textStart >= 0) {
                out += BodySegment.Text(textStart, pos - 1)
                textStart = -1
            }
            out += BodySegment.Image(id, pos, lineEnd)
        } else if (textStart < 0) {
            textStart = pos
        }
        if (nl < 0) {
            if (textStart >= 0) out += BodySegment.Text(textStart, lineEnd)
            break
        }
        pos = nl + 1
    }
    return out
}

/** Puts an image on its own line at [cursor] (splitting the line there). Returns the new text and a cursor just after it. */
fun insertInlineImage(text: String, cursor: Int, mediaId: String): Pair<String, Int> {
    val c = cursor.coerceIn(0, text.length)
    val before = text.substring(0, c)
    val after = text.substring(c)
    // Always keep an editable line above the image.
    val lead = if (before.isEmpty() || !before.endsWith("\n")) "\n" else ""
    val head = before + lead + inlineImageToken(mediaId) + "\n"
    return (head + after) to head.length
}

/** Takes every line that shows [mediaId] out of the text (the attachment itself stays). */
fun removeInlineImage(text: String, mediaId: String): String =
    text.lines().filterNot { inlineImageId(it) == mediaId }.joinToString("\n")

/** Moves the image line that starts at [tokenStart] one line up or down. Null when it cannot move. */
fun moveInlineImage(text: String, tokenStart: Int, up: Boolean): String? {
    val lines = text.split('\n').toMutableList()
    var offset = 0
    var idx = -1
    for (i in lines.indices) {
        if (offset == tokenStart) { idx = i; break }
        offset += lines[i].length + 1
    }
    if (idx < 0) return null
    val target = if (up) idx - 1 else idx + 1
    if (target !in lines.indices) return null
    val moved = lines.removeAt(idx)
    lines.add(target, moved)
    if (inlineImageId(lines.first()) != null) lines.add(0, "")
    if (inlineImageId(lines.last()) != null) lines.add("")
    return lines.joinToString("\n")
}

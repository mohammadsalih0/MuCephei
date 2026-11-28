package com.mucephei.app.util

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.mucephei.app.data.model.TodoProgress

/**
 * Checklists live inside Note.bodyText as plain markdown task lines:
 *
 *     - [ ] open item
 *     - [x] finished item
 *
 * Nothing else about the data model changes, so P2P sync, backups and search keep working.
 */

// groups: 1 indent, 2 bullet, 3 space after bullet, 4 check char, 5 space after box, 6 text
private val CHECKLIST_REGEX = Regex("""^(\s*)([-*+])(\s+)\[([ xX])\](\s+|$)(.*)$""")
private val BULLET_REGEX = Regex("""^(\s*)([-*+]|\d+[.)])\s+""")

data class ChecklistLine(
    val lineIndex: Int,
    val checked: Boolean,
    val text: String,
    /** Absolute offset in the body where "- [ ] " begins (after any indent). */
    val markerStart: Int,
    val markerLength: Int,
    /** Absolute offset of the character inside the brackets. */
    val boxIndex: Int
)

fun parseChecklistLines(body: String): List<ChecklistLine> {
    if (body.isEmpty()) return emptyList()
    val result = mutableListOf<ChecklistLine>()
    var offset = 0
    body.split('\n').forEachIndexed { index, raw ->
        val line = raw.trimEnd('\r')
        val m = CHECKLIST_REGEX.matchEntire(line)
        if (m != null) {
            val indentLen = m.groupValues[1].length
            val bulletLen = m.groupValues[2].length
            val gapLen = m.groupValues[3].length
            val afterBoxLen = m.groupValues[5].length
            result.add(
                ChecklistLine(
                    lineIndex = index,
                    checked = m.groupValues[4] != " ",
                    text = m.groupValues[6],
                    markerStart = offset + indentLen,
                    markerLength = bulletLen + gapLen + 3 + afterBoxLen,
                    boxIndex = offset + indentLen + bulletLen + gapLen + 1
                )
            )
        }
        offset += raw.length + 1
    }
    return result
}

fun toggleChecklistItem(body: String, lineIndex: Int): String {
    val item = parseChecklistLines(body).firstOrNull { it.lineIndex == lineIndex } ?: return body
    val replacement = if (item.checked) ' ' else 'x'
    return body.substring(0, item.boxIndex) + replacement + body.substring(item.boxIndex + 1)
}

fun checklistProgress(body: String): TodoProgress {
    val items = parseChecklistLines(body)
    return TodoProgress(total = items.size, completed = items.count { it.checked })
}

/**
 * Call from the editor's onValueChange. When Enter was just pressed on a checklist line, start a
 * new "- [ ] " item; when Enter was pressed on an empty item, leave the list instead.
 */
fun continueChecklistOnEnter(old: TextFieldValue, new: TextFieldValue): TextFieldValue {
    if (!new.selection.collapsed) return new
    if (new.text.length != old.text.length + 1) return new
    val cursor = new.selection.start
    if (cursor < 1 || new.text[cursor - 1] != '\n') return new
    if (new.text.removeRange(cursor - 1, cursor) != old.text) return new

    val lineStart = if (cursor < 2) 0 else new.text.lastIndexOf('\n', cursor - 2) + 1
    val line = new.text.substring(lineStart, cursor - 1)
    val m = CHECKLIST_REGEX.matchEntire(line) ?: return new

    if (m.groupValues[6].isBlank()) {
        val text = new.text.substring(0, lineStart) + new.text.substring(cursor - 1)
        return TextFieldValue(text, TextRange(lineStart))
    }
    val prefix = m.groupValues[1] + "- [ ] "
    val text = new.text.substring(0, cursor) + prefix + new.text.substring(cursor)
    return TextFieldValue(text, TextRange(cursor + prefix.length))
}

/** Turns the line under the cursor into a checklist item, or back into plain text. */
fun toggleChecklistAtCursor(value: TextFieldValue): TextFieldValue {
    val text = value.text
    val pos = value.selection.start.coerceIn(0, text.length)
    val lineStart = if (pos == 0) 0 else text.lastIndexOf('\n', pos - 1) + 1
    val lineEnd = text.indexOf('\n', pos).let { if (it < 0) text.length else it }
    val line = text.substring(lineStart, lineEnd)

    val m = CHECKLIST_REGEX.matchEntire(line)
    val newLine = if (m != null) {
        m.groupValues[1] + m.groupValues[6]
    } else {
        val bullet = BULLET_REGEX.find(line)
        val indent = bullet?.groupValues?.get(1) ?: line.takeWhile { it == ' ' || it == '\t' }
        val content = if (bullet != null) line.substring(bullet.value.length) else line.trimStart()
        indent + "- [ ] " + content
    }
    val newText = text.substring(0, lineStart) + newLine + text.substring(lineEnd)
    val newCursor = (pos + (newLine.length - line.length)).coerceIn(lineStart, lineStart + newLine.length)
    return TextFieldValue(newText, TextRange(newCursor))
}

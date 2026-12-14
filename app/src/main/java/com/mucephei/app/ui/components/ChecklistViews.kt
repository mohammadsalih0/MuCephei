package com.mucephei.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.mucephei.app.data.model.TodoProgress
import com.mucephei.app.theme.HandwritingTypography
import com.mucephei.app.util.continueChecklistOnEnter
import com.mucephei.app.util.parseChecklistLines
import com.mucephei.app.util.toggleChecklistItem

/**
 * Card body: plain text when the note has no checklist lines, otherwise text lines interleaved
 * with tappable round checkboxes. [onBodyChange] receives the new body when a box is toggled;
 * pass null to render the boxes read-only.
 */
@Composable
fun NoteBodyPreview(
    body: String,
    textStyle: TextStyle,
    textColor: Color,
    accent: Color,
    onBodyChange: ((String) -> Unit)?,
    modifier: Modifier = Modifier,
    /** Feed cards show only the start of a note; the full text is loaded when the note is opened. */
    maxLines: Int = Int.MAX_VALUE,
    maxChars: Int = Int.MAX_VALUE
) {
    val fullBody = body
    val shown = remember(fullBody, maxLines, maxChars) { previewOfBody(fullBody, maxLines, maxChars) }
    val truncated = shown.length < fullBody.length
    // A checklist tick in the preview is written back into the full text, keeping the unseen rest.
    val onBodyChange: ((String) -> Unit)? = onBodyChange?.let { cb ->
        { changed: String -> cb(changed + fullBody.substring(shown.length)) }
    }
    val body = shown
    val items = remember(body) { parseChecklistLines(body) }
    if (items.isEmpty()) {
        if (looksLikeMarkdown(body)) {
            MarkdownText(text = body, style = textStyle, color = textColor, modifier = modifier.fillMaxWidth())
        } else {
            LinkifiedText(text = body, style = textStyle, color = textColor, modifier = modifier.fillMaxWidth())
        }
        if (truncated) MoreMarker(textColor)
        return
    }
    val byLine = remember(items) { items.associateBy { it.lineIndex } }
    val lines = remember(body) { body.split('\n') }

    Column(modifier = modifier.fillMaxWidth()) {
        lines.forEachIndexed { index, raw ->
            val item = byLine[index]
            when {
                item != null -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .then(
                                    if (onBodyChange != null) {
                                        Modifier.clickable { onBodyChange(toggleChecklistItem(body, index)) }
                                    } else Modifier
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(18.dp)
                                    .clip(CircleShape)
                                    .background(if (item.checked) accent.copy(alpha = 0.85f) else Color.Transparent)
                                    .border(1.5.dp, accent.copy(alpha = if (item.checked) 0.85f else 0.7f), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                if (item.checked) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = "Done",
                                        tint = Color.White,
                                        modifier = Modifier.size(12.dp)
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        LinkifiedText(
                            text = item.text,
                            style = textStyle.copy(
                                textDecoration = if (item.checked) TextDecoration.LineThrough else TextDecoration.None
                            ),
                            color = if (item.checked) textColor.copy(alpha = 0.5f) else textColor,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                com.mucephei.app.util.inlineImageId(raw) != null -> Unit // shown in the photo grid, not as text
                raw.isBlank() -> Spacer(modifier = Modifier.height(6.dp))
                else -> LinkifiedText(
                    text = raw,
                    style = textStyle,
                    color = textColor,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp)
                )
            }
        }
            if (truncated) MoreMarker(textColor)
    }
}

/** Shows "- [ ] " as a round glyph in the editor and dims + strikes finished lines. */
class ChecklistVisualTransformation(
    private val accent: Color,
    private val doneColor: Color
) : VisualTransformation {

    override fun filter(text: AnnotatedString): TransformedText {
        val src = text.text
        val items = parseChecklistLines(src)
        if (items.isEmpty()) return TransformedText(text, OffsetMapping.Identity)

        // Each segment: [origStart, origLength, transformedStart]
        val segments = ArrayList<IntArray>(items.size)
        var cursor = 0
        var transformedLen = 0

        val out = buildAnnotatedString {
            for (item in items) {
                val ms = item.markerStart
                val ml = item.markerLength
                append(src.substring(cursor, ms))
                transformedLen += ms - cursor

                segments.add(intArrayOf(ms, ml, transformedLen))
                pushStyle(SpanStyle(color = accent))
                append(if (item.checked) "\u2611 " else "\u2610 ")
                pop()
                transformedLen += 2
                cursor = ms + ml

                if (item.checked) {
                    val e = src.indexOf('\n', cursor)
                    val lineEnd = if (e < 0) src.length else e
                    pushStyle(SpanStyle(color = doneColor, textDecoration = TextDecoration.LineThrough))
                    append(src.substring(cursor, lineEnd))
                    pop()
                    transformedLen += lineEnd - cursor
                    cursor = lineEnd
                }
            }
            append(src.substring(cursor))
            transformedLen += src.length - cursor
        }

        val mapping = object : OffsetMapping {
            override fun originalToTransformed(offset: Int): Int {
                var shift = 0
                for (s in segments) {
                    val os = s[0]
                    val ol = s[1]
                    val ts = s[2]
                    if (offset >= os + ol) {
                        shift += ol - 2
                    } else if (offset > os) {
                        return ts + minOf(offset - os, 2)
                    } else {
                        break
                    }
                }
                return (offset - shift).coerceIn(0, transformedLen)
            }

            override fun transformedToOriginal(offset: Int): Int {
                var shift = 0
                for (s in segments) {
                    val os = s[0]
                    val ol = s[1]
                    val ts = s[2]
                    if (offset >= ts + 2) {
                        shift += ol - 2
                    } else if (offset > ts) {
                        return os + 2
                    } else {
                        break
                    }
                }
                return (offset + shift).coerceIn(0, src.length)
            }
        }
        return TransformedText(out, mapping)
    }
}

/**
 * Note body editor. Behaves like a normal multi-line text field, plus:
 *  - "- [ ] " lines show as round glyphs and tapping a glyph toggles it
 *  - Enter on a checklist line starts the next item (Enter on an empty item ends the list)
 */
@Composable
fun NoteBodyEditor(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    textStyle: TextStyle,
    accent: Color,
    containerColor: Color,
    placeholder: String,
    focusRequester: FocusRequester,
    modifier: Modifier = Modifier
) {
    val doneColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
    val codeBg = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
    val showMarkdownSymbols = MarkdownSymbols.show
    val transformation = remember(accent, doneColor, codeBg, showMarkdownSymbols) {
        MarkdownStyledTransformation(ChecklistVisualTransformation(accent, doneColor), accent, doneColor, codeBg, showMarkdownSymbols)
    }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val latestValue by rememberUpdatedState(value)
    val latestOnChange by rememberUpdatedState(onValueChange)

    Box(
        modifier = modifier
            .background(containerColor)
            .padding(16.dp)
    ) {
        BasicTextField(
            value = value,
            onValueChange = { new -> onValueChange(continueChecklistOnEnter(value, new)) },
            textStyle = textStyle,
            cursorBrush = SolidColor(accent),
            visualTransformation = transformation,
            onTextLayout = { layout = it },
            decorationBox = { inner ->
                Box {
                    if (value.text.isEmpty()) {
                        Text(
                            text = placeholder,
                            style = HandwritingTypography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f)
                        )
                    }
                    inner()
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(focusRequester)
                .pointerInput(transformation) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        val up = waitForUpOrCancellation(PointerEventPass.Initial)
                            ?: return@awaitEachGesture
                        val l = layout ?: return@awaitEachGesture
                        val current = latestValue
                        val items = parseChecklistLines(current.text)
                        if (items.isEmpty()) return@awaitEachGesture

                        val transformedOffset = l.getOffsetForPosition(up.position)
                        val originalOffset = transformation
                            .filter(AnnotatedString(current.text))
                            .offsetMapping
                            .transformedToOriginal(transformedOffset)
                        val hit = items.firstOrNull {
                            originalOffset >= it.markerStart && originalOffset < it.markerStart + it.markerLength
                        }
                        if (hit != null) {
                            up.consume()
                            latestOnChange(
                                current.copy(text = toggleChecklistItem(current.text, hit.lineIndex))
                            )
                        }
                    }
                }
        )
    }
}

/** Small pill above the editor: adds/removes a checklist marker on the current line. */
@Composable
fun ChecklistChip(
    progress: TodoProgress,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(accent.copy(alpha = 0.14f))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.CheckBox,
            contentDescription = null,
            tint = accent,
            modifier = Modifier.size(16.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = if (progress.total > 0) "Checklist \u00B7 ${progress.completed}/${progress.total}" else "Add checklist",
            style = HandwritingTypography.labelMedium,
            color = accent
        )
    }
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun NoteBodyPreviewPreview() {
    NoteBodyPreview(
        body = "Sample body",
        textStyle = TextStyle.Default,
        textColor = Color.White,
        accent = Color.Cyan,
        onBodyChange = {}
    )
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun ChecklistChipPreview() {
    ChecklistChip(
        progress = TodoProgress(0, 0),
        accent = Color.Cyan,
        onClick = {}
    )
}



/** The first [maxLines] lines of [body], cut at [maxChars] on a line break where possible. Always a prefix of [body]. */
fun previewOfBody(body: String, maxLines: Int, maxChars: Int): String {
    if (maxLines == Int.MAX_VALUE && maxChars == Int.MAX_VALUE) return body
    var end = body.length
    if (end > maxChars) {
        val cut = body.lastIndexOf('\n', maxChars)
        end = if (cut > maxChars / 2) cut else maxChars
    }
    var lines = 0
    var i = 0
    while (i < end) {
        if (body[i] == '\n') {
            lines++
            if (lines >= maxLines) { end = i; break }
        }
        i++
    }
    return body.substring(0, end)
}

@androidx.compose.runtime.Composable
private fun MoreMarker(color: Color) {
    Text(
        text = "\u2026",
        style = HandwritingTypography.labelLarge,
        color = color.copy(alpha = 0.6f)
    )
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun NoteBodyEditorPreview() {
    NoteBodyEditor(
        value = androidx.compose.ui.text.input.TextFieldValue("Preview"),
        onValueChange = {},
        textStyle = androidx.compose.ui.text.TextStyle.Default,
        accent = androidx.compose.ui.graphics.Color(0xFFE8A25C),
        containerColor = androidx.compose.ui.graphics.Color(0xFFE8A25C),
        placeholder = "Preview",
        focusRequester = androidx.compose.ui.focus.FocusRequester()
    )
}

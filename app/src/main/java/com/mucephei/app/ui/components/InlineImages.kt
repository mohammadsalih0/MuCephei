package com.mucephei.app.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.mucephei.app.data.model.MediaItem
import com.mucephei.app.theme.HandwritingTypography
import com.mucephei.app.util.BodySegment
import com.mucephei.app.util.hasInlineImages
import com.mucephei.app.util.moveInlineImage
import com.mucephei.app.util.removeInlineImage
import com.mucephei.app.util.splitBodySegments

/**
 * The note body as a document: text editors with the images between them, in the order they sit in the text.
 *
 * The text (with its inline-image lines) stays the single source of truth: [value] / [onValueChange] work on the whole
 * body exactly like a plain [NoteBodyEditor], so the checklist, voice and AI features keep working. A body with no
 * inline images is shown by one [NoteBodyEditor], the same as before.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SegmentedNoteBody(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    media: List<MediaItem>,
    textStyle: TextStyle,
    accent: Color,
    containerColor: Color,
    placeholder: String,
    focusRequester: FocusRequester,
    onImageClick: (MediaItem) -> Unit,
    onImageLongClick: (MediaItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val text = value.text
    if (!hasInlineImages(text)) {
        NoteBodyEditor(
            value = value,
            onValueChange = onValueChange,
            textStyle = textStyle,
            accent = accent,
            containerColor = containerColor,
            placeholder = placeholder,
            focusRequester = focusRequester,
            modifier = modifier
        )
        return
    }

    val segments = remember(text) { splitBodySegments(text) }
    val firstText = segments.indexOfFirst { it is BodySegment.Text }
    fun replaceBody(newText: String) {
        onValueChange(TextFieldValue(newText, TextRange(value.selection.start.coerceAtMost(newText.length))))
    }

    Column(modifier = modifier) {
        segments.forEachIndexed { index, seg ->
            when (seg) {
                is BodySegment.Text -> key("t$index") {
                    val caret = value.selection.takeIf { it.collapsed && it.start in seg.start..seg.end }?.let { it.start - seg.start }
                    SegmentTextEditor(
                        segText = text.substring(seg.start, seg.end),
                        caret = caret,
                        textStyle = textStyle,
                        accent = accent,
                        containerColor = containerColor,
                        placeholder = if (index == firstText) placeholder else "",
                        onEdit = { v ->
                            val newFull = text.replaceRange(seg.start, seg.end, v.text)
                            onValueChange(
                                TextFieldValue(newFull, TextRange(seg.start + v.selection.start, seg.start + v.selection.end))
                            )
                        }
                    )
                }
                is BodySegment.Image -> key("i${seg.mediaId}$index") {
                    val item = media.firstOrNull { it.id == seg.mediaId }
                    InlineImageBlock(
                        item = item,
                        onClick = { item?.let(onImageClick) },
                        onLongClick = { item?.let(onImageLongClick) },
                        onUp = { moveInlineImage(text, seg.start, up = true)?.let(::replaceBody) },
                        onDown = { moveInlineImage(text, seg.start, up = false)?.let(::replaceBody) },
                        onRemove = { replaceBody(removeInlineImage(text, seg.mediaId)) }
                    )
                }
            }
        }
    }
}

/** One text run. It keeps its own field state (cursor, IME composition) and only follows the body when the text differs. */
@Composable
private fun SegmentTextEditor(
    segText: String,
    caret: Int?,
    textStyle: TextStyle,
    accent: Color,
    containerColor: Color,
    placeholder: String,
    onEdit: (TextFieldValue) -> Unit
) {
    var tfv by remember { mutableStateOf(TextFieldValue(segText, TextRange(caret ?: segText.length))) }
    LaunchedEffect(segText) {
        if (tfv.text != segText) tfv = TextFieldValue(segText, TextRange(caret ?: segText.length))
    }
    val own = remember { FocusRequester() }
    NoteBodyEditor(
        value = tfv,
        onValueChange = { v ->
            val changed = v.text != tfv.text || v.selection != tfv.selection
            tfv = v
            if (changed) onEdit(v)
        },
        textStyle = textStyle,
        accent = accent,
        containerColor = containerColor,
        placeholder = placeholder,
        focusRequester = own,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun InlineImageBlock(
    item: MediaItem?,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onUp: () -> Unit,
    onDown: () -> Unit,
    onRemove: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
    ) {
        if (item != null) {
            AsyncImage(
                model = rememberThumbModel(item.uri, 1080),
                contentDescription = item.metadata.description ?: item.metadata.title ?: "Image",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 80.dp, max = 420.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            )
        } else {
            Text(
                text = "This image is no longer attached",
                style = HandwritingTypography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                modifier = Modifier.padding(vertical = 12.dp)
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(6.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(Color.Black.copy(alpha = 0.45f))
        ) {
            IconButton(onClick = onUp, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "Move up", tint = Color.White)
            }
            IconButton(onClick = onDown, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Move down", tint = Color.White)
            }
            IconButton(onClick = onRemove, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Rounded.Close, contentDescription = "Remove from text", tint = Color.White)
            }
        }
    }
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun SegmentedNoteBodyPreview() {
    SegmentedNoteBody(
        value = androidx.compose.ui.text.input.TextFieldValue("Preview"),
        onValueChange = {},
        media = listOf(com.mucephei.app.data.model.MediaItem(type = com.mucephei.app.data.model.MediaItemType.PHOTO, uri = "")),
        textStyle = androidx.compose.ui.text.TextStyle.Default,
        accent = androidx.compose.ui.graphics.Color(0xFFE8A25C),
        containerColor = androidx.compose.ui.graphics.Color(0xFFE8A25C),
        placeholder = "Preview",
        focusRequester = androidx.compose.ui.focus.FocusRequester(),
        onImageClick = {},
        onImageLongClick = {}
    )
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun SegmentTextEditorPreview() {
    SegmentTextEditor(
        segText = "Preview",
        caret = 1,
        textStyle = androidx.compose.ui.text.TextStyle.Default,
        accent = androidx.compose.ui.graphics.Color(0xFFE8A25C),
        containerColor = androidx.compose.ui.graphics.Color(0xFFE8A25C),
        placeholder = "Preview",
        onEdit = {}
    )
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun InlineImageBlockPreview() {
    InlineImageBlock(
        item = com.mucephei.app.data.model.MediaItem(type = com.mucephei.app.data.model.MediaItemType.PHOTO, uri = ""),
        onClick = {},
        onLongClick = {},
        onUp = {},
        onDown = {},
        onRemove = {}
    )
}

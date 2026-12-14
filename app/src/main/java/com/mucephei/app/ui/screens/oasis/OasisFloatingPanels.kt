package com.mucephei.app.ui.screens.oasis

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.StickyNote2
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.mucephei.app.data.model.Note
import com.mucephei.app.data.repository.NoteRepository
import com.mucephei.app.theme.HandwritingTypography
import com.mucephei.app.theme.glassCard
import com.mucephei.app.ui.components.AppIcons
import com.mucephei.app.ui.components.MarkdownStyledTransformation
import com.mucephei.app.ui.components.glassAccent
import com.mucephei.app.ui.components.previewOfBody
import com.mucephei.app.ui.screens.Haven
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * The sheet the floating Notes and Haven panels share. It is built like the Ask AI sheet: a dimmed page,
 * a glass panel sliding up from the bottom, a grab handle you can drag down to close it, and a header.
 * Nothing in here exists until a panel is opened, so closed panels cost no CPU or GPU.
 */
@Composable
private fun OasisPanelShell(
    title: String,
    subtitle: String,
    icon: ImageVector,
    heightFraction: Float,
    handlesBottomInsets: Boolean,
    onClose: () -> Unit,
    content: @Composable () -> Unit
) {
    val scope = rememberCoroutineScope()
    val accent = glassAccent()
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    var visible by remember { mutableStateOf(false) }
    var dragOffset by remember { mutableFloatStateOf(0f) }

    fun close() {
        scope.launch {
            visible = false
            delay(220)
            onClose()
        }
    }
    BackHandler { close() }
    LaunchedEffect(Unit) { visible = true }

    Box(modifier = Modifier.fillMaxSize()) {
        AnimatedVisibility(visible = visible, enter = fadeIn(tween(200)), exit = fadeOut(tween(180))) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.22f))
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { close() }
            )
        }
        AnimatedVisibility(
            visible = visible,
            enter = slideInVertically(tween(260)) { it } + fadeIn(tween(200)),
            exit = slideOutVertically(tween(200)) { it } + fadeOut(tween(160)),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            val shape = RoundedCornerShape(32.dp)
            val backing = if (dark) Color(0xFF0D0A14).copy(alpha = 0.78f) else Color.White.copy(alpha = 0.80f)
            Column(
                modifier = Modifier
                    .offset { IntOffset(0, dragOffset.roundToInt().coerceAtLeast(0)) }
                    .padding(horizontal = 10.dp)
                    .then(if (handlesBottomInsets) Modifier else Modifier.navigationBarsPadding().padding(bottom = 10.dp))
                    .fillMaxWidth()
                    .fillMaxHeight(heightFraction)
                    .background(backing, shape)
                    .glassCard(cornerRadius = 32.dp, emphasis = 1.2f)
                    .clip(shape)
            ) {
                Column(
                    modifier = Modifier.draggable(
                        orientation = Orientation.Vertical,
                        state = rememberDraggableState { delta -> dragOffset = (dragOffset + delta).coerceAtLeast(0f) },
                        onDragStopped = { if (dragOffset > 160f) close() else dragOffset = 0f }
                    )
                ) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .padding(top = 10.dp)
                            .width(40.dp)
                            .height(4.dp)
                            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f), CircleShape)
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 18.dp, end = 8.dp, top = 8.dp, bottom = 6.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(34.dp)
                                .background(accent.copy(alpha = 0.20f), CircleShape)
                                .border(1.dp, accent.copy(alpha = 0.45f), CircleShape)
                        ) {
                            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(title, style = HandwritingTypography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                            Text(
                                subtitle,
                                style = HandwritingTypography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                                maxLines = 1
                            )
                        }
                        Box(
                            modifier = Modifier.size(38.dp).clip(CircleShape).clickable { close() },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = "Close",
                                tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) { content() }
            }
        }
    }
}

/**
 * Floating Capsule: a plain list (one-line title, two lines of text) and, on tap, a small editor.
 * Only the first lines of each note are shown in the list; the full text is read when a note is opened.
 */
@Composable
fun OasisNotesPanel(
    repository: NoteRepository,
    editingId: String?,
    onEditingIdChange: (String?) -> Unit,
    onClose: () -> Unit
) {
    val accent = glassAccent()
    val scope = rememberCoroutineScope()
    val allNotes by repository.allNotes.collectAsState(initial = emptyList())
    val notes = remember(allNotes) {
        allNotes.sortedWith(compareByDescending<Note> { it.isPinned }.thenByDescending { it.updatedAt })
    }
    var editing by remember { mutableStateOf<Note?>(null) }
    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf(TextFieldValue("")) }

    fun open(note: Note) {
        editing = note
        title = note.title
        body = TextFieldValue(note.bodyText)
        onEditingIdChange(note.id)
    }

    // Coming back to a minimized panel: reopen the note that was being edited.
    LaunchedEffect(Unit) {
        val id = editingId
        if (id != null && editing == null) {
            repository.getNoteById(id)?.let {
                editing = it
                title = it.title
                body = TextFieldValue(it.bodyText)
            }
        }
    }

    // Minimizing the panel must not lose what was just typed.
    val latestEditing by androidx.compose.runtime.rememberUpdatedState(editing)
    val latestTitle by androidx.compose.runtime.rememberUpdatedState(title)
    val latestBody by androidx.compose.runtime.rememberUpdatedState(body.text)
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose {
            val n = latestEditing
            if (n != null && (latestTitle != n.title || latestBody != n.bodyText) && (latestTitle.isNotBlank() || latestBody.isNotBlank())) {
                kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                    repository.saveNote(n.copy(title = latestTitle, bodyText = latestBody))
                }
            }
        }
    }

    // Save a moment after the last keystroke, and never save an untouched empty note.
    LaunchedEffect(editing?.id, title, body.text) {
        val n = editing ?: return@LaunchedEffect
        if (title == n.title && body.text == n.bodyText) return@LaunchedEffect
        delay(600)
        if (title.isBlank() && body.text.isBlank()) return@LaunchedEffect
        val updated = n.copy(title = title, bodyText = body.text)
        repository.saveNote(updated)
        editing = updated
    }

    OasisPanelShell(
        title = if (editing == null) "Notes" else "Edit note",
        subtitle = if (editing == null) "${notes.size} in Capsule" else "Saved automatically",
        icon = Icons.Rounded.StickyNote2,
        heightFraction = 0.62f,
        handlesBottomInsets = true,
        onClose = onClose
    ) {
        val current = editing
        if (current == null) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .padding(horizontal = 14.dp, vertical = 4.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(accent.copy(alpha = 0.16f))
                        .clickable { open(Note(title = "", bodyText = "")) }
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("New note", style = HandwritingTypography.labelLarge, color = accent)
                }
                LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    items(notes, key = { it.id }) { note ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { scope.launch { open(repository.getNoteById(note.id) ?: note) } }
                                .padding(horizontal = 18.dp, vertical = 9.dp)
                        ) {
                            Text(
                                text = note.title.ifBlank { "Untitled" },
                                style = HandwritingTypography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val preview = previewOfBody(note.bodyText, 2, 160).trim()
                            if (preview.isNotEmpty()) {
                                Text(
                                    text = preview,
                                    style = HandwritingTypography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        } else {
            val codeBg = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
            val dim = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
            val transformation = remember(accent, dim, codeBg) {
                MarkdownStyledTransformation(androidx.compose.ui.text.input.VisualTransformation.None, accent, dim, codeBg)
            }
            Column(modifier = Modifier.fillMaxSize().imePadding().padding(horizontal = 18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier.size(36.dp).clip(CircleShape).clickable {
                            scope.launch {
                                // Flush what is typed before going back to the list.
                                if (title != current.title || body.text != current.bodyText) {
                                    if (title.isNotBlank() || body.text.isNotBlank()) {
                                        repository.saveNote(current.copy(title = title, bodyText = body.text))
                                    }
                                }
                                editing = null
                                onEditingIdChange(null)
                            }
                        },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back to list", tint = accent)
                    }
                    BasicTextField(
                        value = title,
                        onValueChange = { title = it },
                        singleLine = true,
                        textStyle = HandwritingTypography.titleLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                        cursorBrush = SolidColor(accent),
                        decorationBox = { inner ->
                            if (title.isEmpty()) Text("Title", style = HandwritingTypography.titleLarge, color = dim)
                            inner()
                        },
                        modifier = Modifier.weight(1f).padding(start = 6.dp)
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                BasicTextField(
                    value = body,
                    onValueChange = { body = it },
                    textStyle = HandwritingTypography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                    cursorBrush = SolidColor(accent),
                    visualTransformation = transformation,
                    decorationBox = { inner ->
                        if (body.text.isEmpty()) Text("Write something\u2026", style = HandwritingTypography.bodyMedium, color = dim)
                        inner()
                    },
                    modifier = Modifier.weight(1f).fillMaxWidth()
                )
            }
        }
    }
}

/**
 * Floating Haven: the real Haven screen inside the sheet. The conversation is shared (HavenChatHolder), so
 * whatever is said here is in the main Haven page too, and the other way round.
 */
@Composable
fun OasisHavenPanel(repository: NoteRepository, onClose: () -> Unit) {
    OasisPanelShell(
        title = "Haven",
        subtitle = "Same chat as the Haven page",
        icon = AppIcons.Sparkles,
        heightFraction = 0.80f,
        handlesBottomInsets = true,
        onClose = onClose
    ) {
        // Haven wants a pager to navigate with; this one stays on its own page and does nothing.
        val localPager = rememberPagerState(initialPage = 1, pageCount = { 3 })
        Haven(pagerState = localPager, repository = repository)
    }
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun OasisPanelShellPreview() {
    OasisPanelShell(
        title = "Preview",
        subtitle = "Preview",
        icon = androidx.compose.material.icons.Icons.Default.Add,
        heightFraction = 0.5f,
        handlesBottomInsets = false,
        onClose = {},
        content = {}
    )
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun OasisNotesPanelPreview() {
    OasisNotesPanel(
        repository = com.mucephei.app.util.PreviewFakes.repository(),
        editingId = null,
        onEditingIdChange = {},
        onClose = {}
    )
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun OasisHavenPanelPreview() {
    OasisHavenPanel(
        repository = com.mucephei.app.util.PreviewFakes.repository(),
        onClose = {}
    )
}

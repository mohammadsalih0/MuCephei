package com.mucephei.app.ui.screens

import com.mucephei.app.theme.glassPill
import com.mucephei.app.ui.components.GlassPhotoViewer
import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import com.mucephei.app.util.preferredHighestRefreshRate
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import com.mucephei.app.ui.components.floatingBackingCircle
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import com.mucephei.app.ui.components.blockCapsuleSwipe
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.RecordVoiceOver
import com.mucephei.app.ui.components.AttachedAudioTranscribeDialog
import com.mucephei.app.ui.components.ThemedActionButton
import com.mucephei.app.ui.components.ThemedActionTextButton
import com.mucephei.app.ui.components.VoiceTranscribeWidget
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TextButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.setValue
import com.mucephei.app.data.model.tagList
import com.mucephei.app.theme.LocalGlassTheme
import com.mucephei.app.theme.glassCard
import com.mucephei.app.ui.components.MoveToFolderDialog
import com.mucephei.app.ui.components.TagEditorRow
import com.mucephei.app.ui.components.TextInputDialog
import com.mucephei.app.ui.components.buildFolderGroups
import com.mucephei.app.util.normalizeTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.mucephei.app.ui.components.ChecklistChip
import com.mucephei.app.ui.components.NoteBodyEditor
import com.mucephei.app.util.checklistProgress
import com.mucephei.app.util.toggleChecklistAtCursor
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.compose.foundation.horizontalScroll
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.mucephei.app.data.model.MediaItem
import com.mucephei.app.data.model.MediaItemType
import com.mucephei.app.data.model.MediaMetadata
import com.mucephei.app.data.model.Note
import com.mucephei.app.data.repository.NoteRepository
import com.mucephei.app.sync.P2pSyncEngine
import com.mucephei.app.theme.HandwritingTypography
import com.mucephei.app.theme.PaletteEngine
import com.mucephei.app.theme.ThemePreferences
import com.mucephei.app.theme.sketchyBorder
import com.mucephei.app.ui.components.AudioMicroPlayer
import com.mucephei.app.ui.components.ImageLightboxDialog
import com.mucephei.app.ui.components.MediaItemOptionsSheet
import com.mucephei.app.ui.components.VideoPlayerDialog
import com.mucephei.app.ui.components.VoiceRecorderWidget
import com.mucephei.app.util.openDocumentOrMedia
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream

/**
 * Serene Diary Note Editor:
 * - Click anywhere on screen to focus writing (body text field)
 * - Clean text field background without horizontal lines
 * - Bottom action toolbar for Media (Camera, Photo, Video, Voice recording, Documents, Sketch)
 * - Real-time P2P drawing co-op & clear canvas synchronization
 * - Private vs Shared note toggle switch
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun NoteDetailScreen(
    noteId: String?,
    repository: NoteRepository,
    p2pEngine: P2pSyncEngine,
    onBack: () -> Unit,
    onNavigateToHaven: ((HavenRequest) -> Unit)? = null,
    /** False while another page of the pager is showing, so Back is not taken from it. */
    backEnabled: Boolean = true
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val bodyFocusRequester = remember { FocusRequester() }

    val themePrefs = remember { ThemePreferences(context) }
    val textTransparencyEnabled = themePrefs.textTransparencyEnabled
    val textTransparencyAlpha = themePrefs.textTransparencyAlpha

    val textFieldContainerColor = if (textTransparencyEnabled) {
        MaterialTheme.colorScheme.surface.copy(alpha = textTransparencyAlpha)
    } else {
        Color.Transparent
    }

    var currentNote by remember { mutableStateOf(Note(title = "", bodyText = "")) }
    // True once this note was loaded from the journal (as opposed to a brand-new one that has never been saved).
    var existedBefore by remember { mutableStateOf(false) }
    var showAiActions by remember { mutableStateOf(false) }
    var previewMode by remember { mutableStateOf(false) }
    val noteScroll = rememberScrollState()
    // The floating buttons step aside while you read forward or select text, and return when you scroll back.
    var actionsHidden by remember { mutableStateOf(false) }
    LaunchedEffect(noteScroll) {
        var anchor = noteScroll.value
        snapshotFlow { noteScroll.value }.collect { v ->
            val atEnd = noteScroll.maxValue > 0 && v >= noteScroll.maxValue - 4
            when {
                v - anchor > 40 && !atEnd -> { actionsHidden = true; anchor = v }
                anchor - v > 40 || v == 0 || atEnd -> { actionsHidden = false; anchor = v }
            }
        }
    }
    // An image on the clipboard: offers a "Paste image" button (never read until it is tapped).
    var clipHasImage by remember { mutableStateOf(com.mucephei.app.ui.components.ImageClipboard.hasImage(context)) }
    var pasteDismissed by remember { mutableStateOf(false) }
    DisposableEffect(Unit) {
        val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        val listener = android.content.ClipboardManager.OnPrimaryClipChangedListener {
            com.mucephei.app.ui.components.ImageClipboard.onClipChanged(context)
            clipHasImage = com.mucephei.app.ui.components.ImageClipboard.hasImage(context)
            pasteDismissed = false
        }
        cm.addPrimaryClipChangedListener(listener)
        // Copying in another app does not call the listener while this one is in the background: look again on return.
        val owner = context as? androidx.lifecycle.LifecycleOwner
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                com.mucephei.app.ui.components.ImageClipboard.onClipChanged(context)
                val now = com.mucephei.app.ui.components.ImageClipboard.hasImage(context)
                if (now != clipHasImage) pasteDismissed = false
                clipHasImage = now
            }
        }
        owner?.lifecycle?.addObserver(observer)
        onDispose {
            cm.removePrimaryClipChangedListener(listener)
            owner?.lifecycle?.removeObserver(observer)
        }
    }
    var showGenerateImage by remember { mutableStateOf(false) }
    val swipeGuard = com.mucephei.app.ui.components.LocalCapsuleSwipeGuard.current

    // Body editor state keeps the cursor; currentNote.bodyText stays the source of truth for saving.
    var bodyTfv by remember { mutableStateOf(TextFieldValue("")) }
    LaunchedEffect(currentNote.bodyText) {
        if (bodyTfv.text != currentNote.bodyText) {
            bodyTfv = TextFieldValue(currentNote.bodyText, TextRange(currentNote.bodyText.length))
        }
    }
    var isDrawingMode by remember { mutableStateOf(false) }
    var isVoiceRecorderActive by remember { mutableStateOf(false) }
    var isVoiceTranscribeActive by remember { mutableStateOf(false) }

    var activeLightboxMedia by remember { mutableStateOf<MediaItem?>(null) }
    var activeVideoMedia by remember { mutableStateOf<MediaItem?>(null) }
    var selectedMediaForOptions by remember { mutableStateOf<MediaItem?>(null) }

    /** Puts an attached photo into the text at the cursor (see InlineImageTokens). */
    fun insertImageAtCursor(item: MediaItem) {
        val (newText, caret) = com.mucephei.app.util.insertInlineImage(currentNote.bodyText, bodyTfv.selection.start, item.id)
        currentNote = currentNote.copy(bodyText = newText)
        bodyTfv = TextFieldValue(newText, TextRange(caret))
    }
    var showDetailMenu by remember { mutableStateOf(false) }

    /** Puts [text] into the body exactly where the typing cursor is (replacing a selection, if any). */
    fun insertTextAtCursor(text: String) {
        val body = currentNote.bodyText
        val start = bodyTfv.selection.min.coerceIn(0, body.length)
        val end = bodyTfv.selection.max.coerceIn(start, body.length)
        val newText = body.substring(0, start) + text + body.substring(end)
        val caret = start + text.length
        currentNote = currentNote.copy(bodyText = newText)
        bodyTfv = TextFieldValue(newText, TextRange(caret))
    }
    val askAiController = com.mucephei.app.ui.components.LocalAskAi.current
    val noteAskSuggestions = listOf("Summarize this note", "What are the action items?", "What is unclear or missing?")
    // Only offered when Ask AI was opened from inside a note: put the answer into this very note.
    val noteAskExtraActions = listOf(
        com.mucephei.app.ui.components.AskAiAction("Append to this note") { _, answer ->
            val sep = if (currentNote.bodyText.isBlank()) "" else "\n\n"
            currentNote = currentNote.copy(bodyText = currentNote.bodyText + sep + answer)
        },
        com.mucephei.app.ui.components.AskAiAction("Append at cursor") { _, answer -> insertTextAtCursor(answer) }
    )
    val noteAskHavenAction: ((String, String) -> Unit)? = onNavigateToHaven?.let { nav ->
        { kind: String, text: String ->
            nav(
                when (kind) {
                    "summarize" -> HavenRequest.Summarize(text, null)
                    "analyze" -> HavenRequest.AnalyzeNote(title = "Ask AI answer", bodyText = text)
                    else -> HavenRequest.Define(text)
                }
            )
        }
    }
    var showTagDialog by remember { mutableStateOf(false) }
    var showFolderDialog by remember { mutableStateOf(false) }
    val notesForFolders by repository.allNotes.collectAsState(initial = emptyList())
    val existingFolders = remember(notesForFolders) { buildFolderGroups(notesForFolders).map { it.name } }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var transcribingAudioMedia by remember { mutableStateOf<MediaItem?>(null) }

    val sketch = remember { com.mucephei.app.ui.components.SketchState() }

    // Camera capture state
    var cameraCaptureUri by remember { mutableStateOf<Uri?>(null) }
    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        if (success && cameraCaptureUri != null) {
            scope.launch {
                val updated = repository.attachImage(currentNote, cameraCaptureUri!!)
                currentNote = updated
                p2pEngine.broadcastNoteDelta(updated)
            }
        }
    }



    // Rasterize and save freehand drawings into permanent MediaItem
    fun rasterizeAndSaveDrawingsNow() {
        if (!sketch.isEmpty) {
            try {
                val bitmap = com.mucephei.app.ui.components.renderSketchBitmap(sketch)
                if (bitmap != null) {
                    val dir = File(context.filesDir, "mucephei_drawings").apply { mkdirs() }
                    val file = File(dir, "drawing_${System.currentTimeMillis()}.png")
                    FileOutputStream(file).use { out ->
                        bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
                    }
                    bitmap.recycle()
                    if (file.exists() && file.length() > 0) {
                        val mediaItem = MediaItem(
                            type = MediaItemType.DRAWING,
                            uri = file.absolutePath,
                            metadata = MediaMetadata(title = "Handwritten Sketch", fileName = file.name)
                        )
                        currentNote = currentNote.copy(media = currentNote.media + mediaItem)
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
            sketch.clear()
        }
    }

    // Saves and leaves. A brand-new note with no title, no text and no media (or drawing) is an accidental tap on
    // "add note": it is simply discarded, never written to the journal and never synced. A note that already
    // lives in the journal is always saved, so clearing one out is still a normal edit.
    fun closeNote() {
        rasterizeAndSaveDrawingsNow()
        val blankNewNote = !existedBefore &&
            currentNote.title.isBlank() &&
            currentNote.bodyText.isBlank() &&
            currentNote.media.isEmpty()
        if (blankNewNote) {
            onBack()
            return
        }
        scope.launch {
            repository.saveNote(currentNote)
            p2pEngine.broadcastNoteDelta(currentNote)
            onBack()
        }
    }

    // Auto-save on system back button press
    androidx.activity.compose.BackHandler(enabled = backEnabled) { closeNote() }

    // While text is selected, dragging must extend the selection, never turn into a page swipe.
    val selecting = !bodyTfv.selection.collapsed
    LaunchedEffect(selecting) { swipeGuard?.locked = selecting }
    DisposableEffect(Unit) { onDispose { swipeGuard?.locked = false } }

    // Auto-save when leaving or pausing screen
    DisposableEffect(currentNote, sketch) {
        onDispose {
            rasterizeAndSaveDrawingsNow()
            if (currentNote.title.isNotBlank() || currentNote.bodyText.isNotBlank() || currentNote.media.isNotEmpty()) {
                scope.launch {
                    repository.saveNote(currentNote)
                }
            }
        }
    }

    // Tell the rest of the app which note is open, and take in things other screens append to it (an image sent
    // from Oasis, say). They come here instead of going to the database, because this screen writes the note back.
    DisposableEffect(currentNote.id) {
        val id = currentNote.id
        com.mucephei.app.util.NoteInbox.noteOpened(context, id)
        onDispose { com.mucephei.app.util.NoteInbox.noteClosed(id) }
    }
    LaunchedEffect(Unit) {
        com.mucephei.app.util.NoteInbox.appends.collect { a ->
            if (a.noteId == currentNote.id) {
                currentNote = currentNote.copy(
                    bodyText = com.mucephei.app.util.NoteInbox.mergeText(currentNote.bodyText, a.text),
                    media = currentNote.media + a.media
                )
            }
        }
    }

    // Load existing note once on entry
    LaunchedEffect(noteId) {
        if (!noteId.isNullOrBlank()) {
            val loaded = repository.getNoteById(noteId)
            if (loaded != null) {
                currentNote = loaded
                existedBefore = true
            } else {
                // Brand-new note opened from inside a folder starts in that folder.
                repository.consumePendingNewNoteFolder()?.let { f ->
                    currentNote = currentNote.copy(folder = f)
                }
            }
        }
    }

    // Photo picker launcher
    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        uri?.let {
            scope.launch {
                val updated = repository.attachImageAndExtractTheme(currentNote, it)
                currentNote = updated
                p2pEngine.broadcastNoteDelta(updated)
            }
        }
    }



    // Video picker launcher
    val videoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        uri?.let {
            scope.launch {
                val updated = repository.attachVideo(currentNote, it)
                currentNote = updated
                p2pEngine.broadcastNoteDelta(updated)
            }
        }
    }

    // Document picker launcher
    val docPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        uri?.let {
            scope.launch {
                val updated = repository.attachDocument(currentNote, it)
                currentNote = updated
                p2pEngine.broadcastNoteDelta(updated)
            }
        }
    }

    // Replacement picker launcher
    var replacingMediaItem by remember { mutableStateOf<MediaItem?>(null) }
    val replacementPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        uri?.let { newUri ->
            replacingMediaItem?.let { oldItem ->
                val updatedMedia = currentNote.media.map { item ->
                    if (item.id == oldItem.id) {
                        item.copy(uri = newUri.toString(), metadata = item.metadata.copy(fileName = newUri.lastPathSegment ?: "file"))
                    } else item
                }
                currentNote = currentNote.copy(media = updatedMedia)
                replacingMediaItem = null
            }
        }
    }

    // Mic permission launcher
    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            isVoiceRecorderActive = true
        }
    }

    fun requestMicPermissionAndRecord() {
        focusManager.clearFocus()
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            isVoiceRecorderActive = true
        } else {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    // Transcribe permission launcher
    val transcribePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            isVoiceTranscribeActive = true
        }
    }

    fun requestMicPermissionAndTranscribe() {
        focusManager.clearFocus()
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            isVoiceTranscribeActive = true
        } else {
            transcribePermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    val themeColors = currentNote.theme
    val surface = if (themeColors != null) PaletteEngine.hexToColor(themeColors.surfaceColorHex) else MaterialTheme.colorScheme.surface
    val accent = if (themeColors != null) PaletteEngine.hexToColor(themeColors.accentColorHex) else MaterialTheme.colorScheme.primary
    val glass = LocalGlassTheme.current

    // Lightbox, Video, & Media Options Dialogs
    activeLightboxMedia?.let { media ->
        val viewerImages = currentNote.media.filter {
            it.type == MediaItemType.PHOTO || it.type == MediaItemType.DRAWING
        }
        if (viewerImages.isEmpty()) {
            androidx.compose.runtime.SideEffect { activeLightboxMedia = null }
        } else {
            GlassPhotoViewer(
                images = viewerImages,
                startIndex = viewerImages.indexOfFirst { it.id == media.id }.coerceAtLeast(0),
                onDismiss = { activeLightboxMedia = null },
                onRemove = { m ->
                    currentNote = currentNote.copy(media = currentNote.media.filterNot { it.id == m.id })
                },
                onReplace = { old, new ->
                    currentNote = currentNote.copy(
                        media = currentNote.media.map { if (it.id == old.id) new else it }
                    )
                }
            )
        }
    }
    activeVideoMedia?.let { video ->
        VideoPlayerDialog(
            mediaItem = video,
            onDismiss = { activeVideoMedia = null },
            onRemove = {
                currentNote = currentNote.copy(media = currentNote.media.filterNot { it.id == video.id })
                activeVideoMedia = null
            }
        )
    }
    selectedMediaForOptions?.let { media ->
        MediaItemOptionsSheet(
            mediaItem = media,
            onInsertInText = { insertImageAtCursor(media) },
            onCopyImage = {
                com.mucephei.app.ui.components.ImageClipboard.copy(context, media.uri)
                android.widget.Toast.makeText(context, "Image copied", android.widget.Toast.LENGTH_SHORT).show()
            },
            onDismiss = { selectedMediaForOptions = null },
            onReplace = {
                replacingMediaItem = media
                selectedMediaForOptions = null
                replacementPickerLauncher.launch("*/*")
            },
            onDelete = {
                val updatedMedia = currentNote.media.filter { it.id != media.id }
                currentNote = currentNote.copy(
                    media = updatedMedia,
                    bodyText = com.mucephei.app.util.removeInlineImage(currentNote.bodyText, media.id)
                )
                selectedMediaForOptions = null
            },
            onRename = { newTitle ->
                val updatedMedia = currentNote.media.map { item ->
                    if (item.id == media.id) {
                        item.copy(metadata = item.metadata.copy(title = newTitle, fileName = newTitle))
                    } else item
                }
                currentNote = currentNote.copy(media = updatedMedia)
                selectedMediaForOptions = null
            },
            onTranscribe = {
                transcribingAudioMedia = media
                selectedMediaForOptions = null
            },
        )
    }

    transcribingAudioMedia?.let { media ->
        AttachedAudioTranscribeDialog(
            mediaItem = media,
            onTextSegment = { segment ->
                val spacePrefix = if (currentNote.bodyText.isNotEmpty() && (!currentNote.bodyText.endsWith(" ")) && (!segment.startsWith(" "))) " " else ""
                currentNote = currentNote.copy(bodyText = currentNote.bodyText + spacePrefix + segment)
            },
            onDismiss = { transcribingAudioMedia = null },
        )
    }

    if (showTagDialog) {
        TextInputDialog(
            title = "Add tag",
            label = "Tag",
            confirmLabel = "Add",
            onConfirm = { raw ->
                normalizeTag(raw)?.let { tag ->
                    currentNote = currentNote.copy(tags = (currentNote.tagList + tag).distinct())
                }
                showTagDialog = false
            },
            onDismiss = { showTagDialog = false }
        )
    }

    if (showFolderDialog) {
        MoveToFolderDialog(
            folders = existingFolders,
            currentFolder = currentNote.folder,
            onSelect = { f ->
                currentNote = currentNote.copy(folder = f)
                showFolderDialog = false
            },
            onDismiss = { showFolderDialog = false }
        )
    }

    if (showDeleteConfirm) {
        com.mucephei.app.ui.components.GlassConfirmDialog(
            title = "Delete note?",
            message = "This note will be removed from your journal.",
            confirmLabel = "Delete",
            onConfirm = {
                showDeleteConfirm = false
                scope.launch {
                    repository.softDeleteNote(currentNote.id)
                    onBack()
                }
            },
            onDismiss = { showDeleteConfirm = false }
        )
    }

    if (showAiActions) {
        com.mucephei.app.ui.components.NoteAiActionsDialog(
            notes = listOf(currentNote),
            scopeLabel = "Note \u00B7 " + currentNote.title.ifBlank { "Untitled" },
            onApply = { apply ->
                when (apply) {
                    is com.mucephei.app.ui.components.NoteAiApply.ReplaceBody ->
                        currentNote = currentNote.copy(bodyText = apply.text)
                    is com.mucephei.app.ui.components.NoteAiApply.AppendBody -> {
                        val sep = if (currentNote.bodyText.isBlank()) "" else "\n\n"
                        currentNote = currentNote.copy(bodyText = currentNote.bodyText + sep + apply.text)
                    }
                    is com.mucephei.app.ui.components.NoteAiApply.SetTitle ->
                        currentNote = currentNote.copy(title = apply.text)
                    is com.mucephei.app.ui.components.NoteAiApply.InsertAtCursor ->
                        insertTextAtCursor(apply.text)
                    is com.mucephei.app.ui.components.NoteAiApply.AddTags ->
                        currentNote = currentNote.copy(
                            tags = ((currentNote.tags ?: emptyList()) + apply.tagsByNote.values.flatten()).distinct()
                        )
                    is com.mucephei.app.ui.components.NoteAiApply.SaveAsNewNote ->
                        scope.launch { repository.saveNote(Note(title = apply.title, bodyText = apply.body, folder = com.mucephei.app.data.model.HAVEN_AI_FOLDER)) }
                }
            },
            onDismiss = { showAiActions = false },
            allowInsertAtCursor = true,
            onGenerateImage = { showGenerateImage = true },
            onPasteImage = {
                val staged = com.mucephei.app.ui.components.ImageClipboard.stageForPaste(context)
                if (staged == null) {
                    android.widget.Toast.makeText(context, "No image copied yet", android.widget.Toast.LENGTH_SHORT).show()
                } else {
                    scope.launch {
                        currentNote = repository.attachImage(currentNote, staged)
                        android.widget.Toast.makeText(context, "Image added", android.widget.Toast.LENGTH_SHORT).show()
                    }
                }
            }
        )
    }

    if (showGenerateImage) {
        com.mucephei.app.ui.components.GenerateImageDialog(
            onUseImage = { uri ->
                scope.launch {
                    currentNote = repository.attachImage(currentNote, uri)
                    android.widget.Toast.makeText(context, "Image added to the note", android.widget.Toast.LENGTH_SHORT).show()
                }
            },
            onDismiss = { showGenerateImage = false }
        )
    }

    Scaffold(
        modifier = Modifier.fillMaxSize().preferredHighestRefreshRate(),
        topBar = {
            TopAppBar(
                title = {},
                navigationIcon = {
                    IconButton(onClick = { closeNote() }) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                },
                actions = {
                    // Edit: jump into the body editor
                    IconButton(onClick = {
                        runCatching { bodyFocusRequester.requestFocus() }
                        keyboardController?.show()
                    }) {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = "Edit",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    IconButton(onClick = { showDeleteConfirm = true }) {
                        Icon(
                            imageVector = Icons.Rounded.Delete,
                            contentDescription = "Delete Note",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    Box {
                        IconButton(onClick = { showDetailMenu = true }) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = "More options",
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        DropdownMenu(
                            expanded = showDetailMenu,
                            onDismissRequest = { showDetailMenu = false }
                        ) {
                            if (onNavigateToHaven != null) {
                                DropdownMenuItem(
                                    text = { Text("Ask AI Haven") },
                                    leadingIcon = { Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = accent) },
                                    onClick = {
                                        showDetailMenu = false
                                        onNavigateToHaven.invoke(
                                            HavenRequest.AnalyzeNote(
                                                title = currentNote.title.ifBlank { "Untitled Note" },
                                                bodyText = com.mucephei.app.util.stripInlineImageTokens(currentNote.bodyText)
                                            )
                                        )
                                    }
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("Ask AI about this note") },
                                leadingIcon = { Icon(com.mucephei.app.ui.components.AppIcons.Sparkles, contentDescription = null, tint = accent) },
                                onClick = {
                                    showDetailMenu = false
                                    val note = currentNote
                                    askAiController?.open(
                                        com.mucephei.app.ui.components.AskAiRequest(
                                            sourceLabel = "Note \u00B7 " + note.title.ifBlank { "Untitled" },
                                            loader = {
                                                listOf(com.mucephei.app.ui.components.AskAiDocument(note.title.ifBlank { "Untitled" }, com.mucephei.app.util.stripInlineImageTokens(note.bodyText)))
                                            },
                                            suggestions = noteAskSuggestions,
                                            onHavenAction = noteAskHavenAction,
                                            extraActions = noteAskExtraActions
                                        )
                                    )
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Move to folder") },
                                leadingIcon = { Icon(Icons.Rounded.Folder, contentDescription = null, tint = accent) },
                                onClick = {
                                    showDetailMenu = false
                                    showFolderDialog = true
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(if (currentNote.isPinned) "Unpin note" else "Pin note") },
                                leadingIcon = { Icon(Icons.Rounded.PushPin, contentDescription = null, tint = accent) },
                                onClick = {
                                    showDetailMenu = false
                                    currentNote = currentNote.copy(isPinned = !currentNote.isPinned)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(if (currentNote.isPrivate) "Share over P2P" else "Make private") },
                                leadingIcon = {
                                    Icon(
                                        if (currentNote.isPrivate) Icons.Rounded.Lock else Icons.Rounded.Public,
                                        contentDescription = null,
                                        tint = accent
                                    )
                                },
                                onClick = {
                                    showDetailMenu = false
                                    currentNote = currentNote.copy(isPrivate = !currentNote.isPrivate)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(if (com.mucephei.app.ui.components.MarkdownSymbols.show) "Hide markdown symbols" else "Show markdown symbols") },
                                leadingIcon = {
                                    Icon(
                                        if (com.mucephei.app.ui.components.MarkdownSymbols.show) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                        contentDescription = null,
                                        tint = accent
                                    )
                                },
                                onClick = {
                                    showDetailMenu = false
                                    com.mucephei.app.ui.components.MarkdownSymbols.set(
                                        context, !com.mucephei.app.ui.components.MarkdownSymbols.show
                                    )
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(if (currentNote.isFinished) "Mark as draft" else "Mark as ready") },
                                leadingIcon = {
                                    Icon(
                                        if (currentNote.isFinished) Icons.Rounded.Edit else Icons.Rounded.Check,
                                        contentDescription = null,
                                        tint = accent
                                    )
                                },
                                onClick = {
                                    showDetailMenu = false
                                    currentNote = currentNote.copy(isFinished = !currentNote.isFinished)
                                }
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
            )
        },
        containerColor = Color.Transparent
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .padding(horizontal = 14.dp, vertical = 6.dp)
        ) {
            // Main Serene Clean Note Box (Click anywhere to write, no background lines)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .weight(1f)
                    // No card or border around the note: the text sits straight on the wallpaper.
                    .clickable(
                        indication = null,
                        interactionSource = remember { MutableInteractionSource() }
                    ) {
                        runCatching { bodyFocusRequester.requestFocus() }
                        keyboardController?.show()
                    }
            ) {
                // Interactive Text & Media Content Column (No horizontal notebook lines)
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(noteScroll)
                        // Padding inside the scroll: the end of the text can be scrolled up clear of the floating buttons.
                        .padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 96.dp)
                ) {
                    // Handwritten Title Input
                    TextField(
                        value = currentNote.title,
                        onValueChange = { newTitle ->
                            currentNote = currentNote.copy(title = newTitle)
                        },
                        placeholder = {
                            Text(
                                text = "Entry Title...",
                                style = HandwritingTypography.displayMedium,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.40f)
                            )
                        },
                        textStyle = HandwritingTypography.displayMedium.copy(
                            color = MaterialTheme.colorScheme.onSurface
                        ),
                        singleLine = true,
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = if (glass.enabled) Color.Transparent else textFieldContainerColor,
                            unfocusedContainerColor = if (glass.enabled) Color.Transparent else textFieldContainerColor,
                            disabledContainerColor = if (glass.enabled) Color.Transparent else textFieldContainerColor,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Spacer(modifier = Modifier.height(4.dp))

                    // Tags and folder
                    TagEditorRow(
                        tags = currentNote.tagList,
                        folder = currentNote.folder,
                        accent = accent,
                        onRemoveTag = { tag ->
                            currentNote = currentNote.copy(tags = currentNote.tagList - tag)
                        },
                        onAddTag = { showTagDialog = true },
                        onFolderClick = { showFolderDialog = true },
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
                    )

                    // Checklist shortcut: turns the current line into a "- [ ]" item (or back)
                    Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp)) {
                        ChecklistChip(
                            progress = checklistProgress(currentNote.bodyText),
                            accent = accent,
                            onClick = {
                                bodyTfv = toggleChecklistAtCursor(bodyTfv)
                                currentNote = currentNote.copy(bodyText = bodyTfv.text)
                                runCatching { bodyFocusRequester.requestFocus() }
                            }
                        )
                    }

                    // Handwritten Body Input Field (Click anywhere to write & focus)
                    androidx.compose.foundation.text.selection.SelectionContainer {
                        if (previewMode) {
                            com.mucephei.app.ui.components.MarkdownText(
                                text = currentNote.bodyText.ifBlank { "Nothing to preview yet." },
                                style = HandwritingTypography.bodyLarge,
                                selectable = true,
                                media = currentNote.media,
                                onImageClick = { activeLightboxMedia = it },
                                modifier = Modifier.fillMaxWidth().heightIn(min = 200.dp).padding(16.dp)
                            )
                        } else {
                        com.mucephei.app.ui.components.SegmentedNoteBody(
                            value = bodyTfv,
                            onValueChange = { v ->
                                bodyTfv = v
                                if (v.text != currentNote.bodyText) {
                                    currentNote = currentNote.copy(bodyText = v.text)
                                }
                            },
                            media = currentNote.media,
                            onImageClick = { activeLightboxMedia = it },
                            onImageLongClick = { selectedMediaForOptions = it },
                            textStyle = HandwritingTypography.bodyLarge.copy(
                                color = MaterialTheme.colorScheme.onSurface
                            ),
                            accent = accent,
                            containerColor = if (glass.enabled) Color.Transparent else textFieldContainerColor,
                            placeholder = "Write your quiet thoughts, memories, and stories here...",
                            focusRequester = bodyFocusRequester,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 200.dp)
                        )
                        }
                    }

                    // Links in the text open in Oasis, the built-in browser.
                    val noteLinks = remember(currentNote.bodyText) { com.mucephei.app.ui.components.extractUrls(currentNote.bodyText) }
                    if (noteLinks.isNotEmpty()) {
                        val linkOpener = com.mucephei.app.ui.components.LocalLinkOpener.current
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .blockCapsuleSwipe()
                                .horizontalScroll(rememberScrollState())
                        ) {
                            noteLinks.take(8).forEach { url ->
                                com.mucephei.app.ui.components.GlassButton(
                                    text = url.removePrefix("https://").removePrefix("http://").removePrefix("www.").take(30),
                                    icon = Icons.Rounded.Language,
                                    tint = accent,
                                    onClick = {
                                        rasterizeAndSaveDrawingsNow()
                                        scope.launch { repository.saveNote(currentNote) }
                                        com.mucephei.app.ui.components.openLink(context, linkOpener, url)
                                    }
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // The drawing page: a framed canvas with tools. It is saved as a drawing attachment when closed.
                    if (isDrawingMode) {
                        Spacer(modifier = Modifier.height(10.dp))
                        com.mucephei.app.ui.components.SketchPad(
                            state = sketch,
                            accent = accent,
                            hooks = com.mucephei.app.ui.components.rememberSketchSync(p2pEngine, currentNote.id, sketch),
                            onDone = {
                                // Saves the page as a drawing attachment (nothing is saved if it is empty).
                                rasterizeAndSaveDrawingsNow()
                                isDrawingMode = false
                            },
                            onDiscard = {
                                sketch.clear()
                                isDrawingMode = false
                            }
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                    }

                    // Media Items Display Section inside Note
                    if (currentNote.media.isNotEmpty()) {
                        // Gallery: photos and drawings as a horizontal thumbnail strip
                        val imageMedia = currentNote.media.filter { it.type == MediaItemType.PHOTO || it.type == MediaItemType.DRAWING }
                        if (imageMedia.isNotEmpty()) {
                            Text(
                                text = "Gallery",
                                style = HandwritingTypography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .blockCapsuleSwipe()
                                    .horizontalScroll(rememberScrollState())
                            ) {
                                imageMedia.forEach { img ->
                                    AsyncImage(
                                        model = ImageRequest.Builder(context)
                                            .data(com.mucephei.app.ui.components.rememberThumbModel(img.uri, 360))
                                            .memoryCacheKey("thumb:${img.uri}:360")
                                            .size(360, 360)
                                            .crossfade(true)
                                            .build(),
                                        contentDescription = img.metadata.description ?: "Gallery image",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(104.dp)
                                            .clip(RoundedCornerShape(16.dp))
                                            .combinedClickable(
                                                onClick = { activeLightboxMedia = img },
                                                onLongClick = { selectedMediaForOptions = img }
                                            )
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                        }

                        // Audio Media Items
                        val audioMedia = currentNote.media.filter { it.type == MediaItemType.AUDIO }
                        audioMedia.forEach { audioItem ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                AudioMicroPlayer(
                                    mediaItem = audioItem,
                                    accentColor = accent,
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(vertical = 4.dp)
                                )
                                IconButton(onClick = { selectedMediaForOptions = audioItem }) {
                                    Icon(imageVector = Icons.Rounded.MoreVert, contentDescription = "Options", tint = accent)
                                }
                            }
                        }

                        // Video Media Items
                        val videoMedia = currentNote.media.filter { it.type == MediaItemType.VIDEO }
                        videoMedia.forEach { videoItem ->
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(180.dp)
                                    .padding(vertical = 4.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color.Black.copy(alpha = 0.8f))
                                    .combinedClickable(
                                        onClick = { activeVideoMedia = videoItem },
                                        onLongClick = { selectedMediaForOptions = videoItem }
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                if (!videoItem.metadata.thumbnailUri.isNullOrBlank()) {
                                    AsyncImage(
                                        model = ImageRequest.Builder(context)
                                            .data(videoItem.metadata.thumbnailUri)
                                            .size(480, 480)
                                            .build(),
                                        contentDescription = "Video Thumbnail",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(Color.Black.copy(alpha = 0.35f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.PlayCircle,
                                        contentDescription = "Play Video",
                                        tint = Color.White,
                                        modifier = Modifier.size(54.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { selectedMediaForOptions = videoItem },
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .background(Color.Black.copy(alpha = 0.4f), CircleShape)
                                        .padding(2.dp)
                                ) {
                                    Icon(imageVector = Icons.Rounded.MoreVert, contentDescription = "Options", tint = Color.White)
                                }
                            }
                        }

                        // Document Media Items
                        val docMedia = currentNote.media.filter { it.type == MediaItemType.DOCUMENT }
                        docMedia.forEach { doc ->
                            com.mucephei.app.ui.components.GlassFileChip(
                                item = doc,
                                accent = accent,
                                onClick = { openDocumentOrMedia(context, doc) },
                                onLongClick = { selectedMediaForOptions = doc },
                                onMore = { selectedMediaForOptions = doc },
                                modifier = Modifier.padding(vertical = 4.dp)
                            )
                        }
                    }
                }

                // Floating buttons: view mode, AI Actions, Ask AI. They step aside while you read forward or select
                // text, so they never sit on the words you are trying to read; scrolling back or tapping the small
                // tab brings them back. A "Paste image" button joins them only while an image is on the clipboard.
                if (!isDrawingMode) {
                    val selecting = !bodyTfv.selection.collapsed
                    val showActions = !actionsHidden && !selecting
                    Column(
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 12.dp, bottom = 12.dp)
                    ) {
                        com.mucephei.app.ui.components.AiActionsButton(
                            visible = showActions && clipHasImage && !pasteDismissed,
                            label = "Paste image",
                            icon = Icons.Rounded.Image,
                            onClick = {
                                val at = bodyTfv.selection.start
                                val staged = com.mucephei.app.ui.components.ImageClipboard.stageForPaste(context)
                                if (staged == null) {
                                    android.widget.Toast.makeText(context, "No image copied yet", android.widget.Toast.LENGTH_SHORT).show()
                                } else {
                                    scope.launch {
                                        val updated = repository.attachImage(currentNote, staged)
                                        val added = updated.media.lastOrNull { m -> currentNote.media.none { old -> old.id == m.id } }
                                        if (added != null) {
                                            // Placed in the text where the cursor was (at the end when reading in preview).
                                            val pos = if (previewMode) updated.bodyText.length else at.coerceIn(0, updated.bodyText.length)
                                            val (newText, caret) = com.mucephei.app.util.insertInlineImage(updated.bodyText, pos, added.id)
                                            currentNote = updated.copy(bodyText = newText)
                                            bodyTfv = TextFieldValue(newText, TextRange(caret))
                                        } else {
                                            currentNote = updated
                                        }
                                        p2pEngine.broadcastNoteDelta(updated)
                                        pasteDismissed = true
                                    }
                                }
                            }
                        )
                        Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        com.mucephei.app.ui.components.AiActionsButton(
                            visible = showActions,
                            label = "",
                            icon = if (previewMode) Icons.Rounded.Edit else Icons.Rounded.Visibility,
                            onClick = {
                                focusManager.clearFocus()
                                previewMode = !previewMode
                            }
                        )
                        com.mucephei.app.ui.components.AiActionsButton(
                            visible = showActions,
                            onClick = {
                                focusManager.clearFocus()
                                showAiActions = true
                            }
                        )
                        com.mucephei.app.ui.screens.oasis.OasisAskAiButton(
                            visible = showActions && askAiController != null,
                            onClick = {
                                focusManager.clearFocus()
                                val note = currentNote
                                askAiController?.open(
                                    com.mucephei.app.ui.components.AskAiRequest(
                                        sourceLabel = "Note \u00B7 " + note.title.ifBlank { "Untitled" },
                                        loader = {
                                            listOf(com.mucephei.app.ui.components.AskAiDocument(note.title.ifBlank { "Untitled" }, com.mucephei.app.util.stripInlineImageTokens(note.bodyText)))
                                        },
                                        suggestions = noteAskSuggestions,
                                        onHavenAction = noteAskHavenAction,
                                        extraActions = noteAskExtraActions
                                    )
                                )
                            }
                        )
                    }

                        // The small tab that brings the buttons back after they stepped aside.
                        if (actionsHidden && !selecting) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(40.dp)
                                    .floatingBackingCircle()
                                    .clip(CircleShape)
                                    .clickable { actionsHidden = false }
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoAwesome,
                                    contentDescription = "Show AI buttons",
                                    tint = accent,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }

            }

            // Interactive Voice Recording Widget
            if (isVoiceRecorderActive) {
                Spacer(modifier = Modifier.height(8.dp))
                VoiceRecorderWidget(
                    onRecordingComplete = { audioItem ->
                        currentNote = currentNote.copy(media = currentNote.media + audioItem)
                        isVoiceRecorderActive = false
                    },
                    onCancel = { isVoiceRecorderActive = false }
                )
            }

            // Interactive Voice Transcribe Widget
            if (isVoiceTranscribeActive) {
                Spacer(modifier = Modifier.height(8.dp))
                VoiceTranscribeWidget(
                    onTextSegment = { segment ->
                        val spacePrefix = if (currentNote.bodyText.isNotEmpty() && (!currentNote.bodyText.endsWith(" ")) && (!segment.startsWith(" "))) " " else ""
                        currentNote = currentNote.copy(bodyText = currentNote.bodyText + spacePrefix + segment)
                    },
                    onTranscriptionComplete = { audioItem ->
                        if (audioItem.uri.startsWith("/")) {
                            currentNote = currentNote.copy(media = currentNote.media + audioItem)
                        }
                        isVoiceTranscribeActive = false
                    },
                    onCancel = { isVoiceTranscribeActive = false },
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            // BOTTOM ACTION TOOLBAR
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (glass.enabled) {
                            Modifier.glassPill(cornerRadius = 30.dp, emphasis = 0.5f)
                        } else {
                            Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .background(surface.copy(alpha = 0.85f))
                                .sketchyBorder(color = accent.copy(alpha = 0.25f), strokeWidth = 1.dp)
                        }
                    )
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceAround,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Camera Capture Button
                ThemedActionButton(
                    onClick = {
                        focusManager.clearFocus()
                        try {
                            val photoFile = File(context.cacheDir, "cam_${System.currentTimeMillis()}.jpg")
                            val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", photoFile)
                            cameraCaptureUri = uri
                            cameraLauncher.launch(uri)
                        } catch (e: Exception) {
                            e.printStackTrace()
                        }
                    },
                    icon = Icons.Rounded.CameraAlt,
                    contentDescription = "Capture Photo",
                    tint = accent,
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                )

                // Photo Attachment Button
                ThemedActionButton(
                    onClick = {
                        focusManager.clearFocus()
                        imagePickerLauncher.launch("image/*")
                    },
                    icon = Icons.Rounded.Image,
                    contentDescription = "Attach Image",
                    tint = accent,
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                )

                // Video Attachment Button
                ThemedActionButton(
                    onClick = {
                        focusManager.clearFocus()
                        videoPickerLauncher.launch("video/*")
                    },
                    icon = Icons.Rounded.Videocam,
                    contentDescription = "Attach Video",
                    tint = accent,
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                )

                // Attach Document Button
                ThemedActionButton(
                    onClick = {
                        focusManager.clearFocus()
                        docPickerLauncher.launch("*/*")
                    },
                    icon = Icons.Rounded.Description,
                    contentDescription = "Attach Document",
                    tint = accent,
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                )

                // Voice Recording Button
                ThemedActionButton(
                    onClick = {
                        requestMicPermissionAndRecord()
                    },
                    icon = Icons.Rounded.Mic,
                    contentDescription = "Voice Memo",
                    tint = accent,
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                )

                // Voice Transcribe Button
                ThemedActionButton(
                    onClick = {
                        requestMicPermissionAndTranscribe()
                    },
                    icon = Icons.Rounded.RecordVoiceOver,
                    contentDescription = "Voice Transcribe",
                    tint = accent,
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                )

                // Drawing Mode Toggle
                ThemedActionButton(
                    onClick = {
                        focusManager.clearFocus()
                        // Leaving drawing mode saves the page as an attachment.
                        if (isDrawingMode) rasterizeAndSaveDrawingsNow()
                        isDrawingMode = !isDrawingMode
                    },
                    icon = Icons.Rounded.Brush,
                    contentDescription = "Drawing Mode",
                    tint = if (isDrawingMode) Color(0xFFE76F51) else accent,
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                )

                // Clear Canvas Button (when drawing mode is active)
                if (isDrawingMode) {
                    ThemedActionButton(
                        onClick = {
                            sketch.clear()
                            p2pEngine.sendSketch(com.mucephei.app.sync.SketchMsg(currentNote.id, "clear"))
                        },
                        icon = Icons.Rounded.Clear,
                        contentDescription = "Clear Canvas",
                        tint = Color.Red,
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                    )
                }
            }
        }
    }
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun NoteDetailScreenPreview() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val db = remember {
        androidx.room.Room.inMemoryDatabaseBuilder(context, com.mucephei.app.data.db.AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }
    val repo = remember { NoteRepository(context, db.noteDao()) }
    val p2p = remember { P2pSyncEngine(db.noteDao(), repo.mediaDirectory) }
    com.mucephei.app.theme.GlassMaterialTheme(
        colorScheme = androidx.compose.material3.darkColorScheme(),
        typography = androidx.compose.material3.Typography(),
        glassify = true
    ) {
        NoteDetailScreen(
            noteId = null,
            repository = repo,
            p2pEngine = p2p,
            onBack = {}
        )
    }
}



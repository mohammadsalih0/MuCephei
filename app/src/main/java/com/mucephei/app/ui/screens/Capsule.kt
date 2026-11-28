package com.mucephei.app.ui.screens

import com.mucephei.app.ui.components.MovableFloating
import com.mucephei.app.ui.components.GlassConfirmDialog
import com.mucephei.app.ui.components.AiActionsButton
import com.mucephei.app.ui.components.NoteAiActionsDialog
import com.mucephei.app.ui.components.NoteAiApply
import com.mucephei.app.util.applyManualOrder
import com.mucephei.app.util.NoteOrderStore
import com.mucephei.app.ui.components.glassAccent
import com.mucephei.app.ui.components.noteDragReorder
import com.mucephei.app.ui.components.NoteDragState
import com.mucephei.app.ui.components.NoteDragOverlay
import com.mucephei.app.ui.components.DropMode
import com.mucephei.app.ui.components.DragItem
import com.mucephei.app.ui.components.LocalAskAi
import com.mucephei.app.ui.components.AskAiRequest
import com.mucephei.app.ui.components.AskAiDocument
import com.mucephei.app.ui.components.AppIcons
import kotlinx.coroutines.delay
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import com.mucephei.app.ui.components.VideoPlayerDialog
import androidx.compose.runtime.SideEffect
import com.mucephei.app.ui.components.GlassPhotoViewer
import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import com.mucephei.app.util.preferredHighestRefreshRate
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddReaction
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pin
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.SystemUpdate
import com.mucephei.app.update.UpdateInfo
import com.mucephei.app.update.UpdateManager
import com.mucephei.app.ui.dialogs.UpdateAvailableDialog
import com.mucephei.app.sync.P2pConnectionStatus
import com.mucephei.app.sync.isLinked
import com.mucephei.app.ui.components.LiveCollaborativeCanvasDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.mucephei.app.data.model.Note
import com.mucephei.app.data.model.NoteTheme
import com.mucephei.app.data.model.ReactionSticker
import com.mucephei.app.data.model.StickerType
import com.mucephei.app.data.model.ThemePreset
import com.mucephei.app.data.repository.NoteRepository
import com.mucephei.app.sync.P2pSyncEngine
import com.mucephei.app.theme.GarnetStarIcon
import com.mucephei.app.theme.HandwritingTypography
import com.mucephei.app.theme.sketchyBorder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.runtime.LaunchedEffect
import com.mucephei.app.theme.LocalGlassTheme
import com.mucephei.app.ui.components.CapsuleFabCluster
import com.mucephei.app.ui.components.CapsuleHeader
import com.mucephei.app.data.model.tagList
import com.mucephei.app.ui.components.FolderStackCard
import com.mucephei.app.ui.components.MoveToFolderDialog
import com.mucephei.app.ui.components.NoteFeedCard
import com.mucephei.app.ui.components.TextInputDialog
import com.mucephei.app.ui.components.buildFolderGroups
import com.mucephei.app.ui.components.ThemedActionButton
import com.mucephei.app.ui.components.ThemedActionTextButton
import com.mucephei.app.ui.components.REACTION_OPTIONS
import com.mucephei.app.ui.components.VoiceRecorderWidget
import com.mucephei.app.util.stripInlineImageTokens
import com.mucephei.app.ui.dialogs.AboutDialog
import kotlinx.coroutines.launch
import java.io.File

/**
 * Serene Capsule Screen (formerly MainFeedScreen):
 * - Top Bar with GarnetStarIcon emblem & Settings icon
 * - Quick Mic FAB & Camera FAB with stop/save toggle support and automatic permissions
 * - Reaction-specific filtering & category tabs
 * - Multi-select mode & Favorites (🌸) tab
 * - Modernized themed action buttons with proper spacing and alignment from right edge.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun Capsule(
    repository: NoteRepository,
    p2pEngine: P2pSyncEngine,
    currentPreset: ThemePreset = ThemePreset.DESERT_DAWN,
    currentWallpaperUri: String? = null,
    currentBlurRadius: Float = 10f,
    currentWallpaperAlpha: Float = 0.72f,
    currentVectorOpacity: Float = 0.05f,
    isHideVectors: Boolean = false,
    isAutoNightMode: Boolean = false,
    fontScale: Float = 1.0f,
    isGridView: Boolean = false,
    isGlassifyEnabled: Boolean = true,
    onNoteSelected: (String) -> Unit,
    onCreateNewNote: () -> Unit,
    onOpenBackupDialog: () -> Unit,
    onCustomThemeExtracted: (NoteTheme) -> Unit,
    onPresetSelected: (ThemePreset) -> Unit = {},
    onWallpaperChanged: (String?, Float) -> Unit = { _, _ -> },
    onWallpaperAlphaChanged: (Float) -> Unit = {},
    onVectorOpacityChanged: (Float) -> Unit = {},
    onHideVectorsToggled: (Boolean) -> Unit = {},
    onAutoNightModeToggled: (Boolean) -> Unit = {},
    onFontScaleChanged: (Float) -> Unit = {},
    onGridViewToggled: (Boolean) -> Unit = {},
    onGlassifyToggled: (Boolean) -> Unit = {},
    onNavigateToHaven: ((HavenRequest) -> Unit)? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val syncState by p2pEngine.syncState.collectAsState()
    var searchQuery by remember { mutableStateOf("") }
    var selectedFilterTab by remember { mutableStateOf(0) } // 0: All, 1: Drafts, 2: Done, 3: Favorites (🌸), 4: Reaction Filter
    var selectedReactionFilter by remember { mutableStateOf(StickerType.HEART) }
    var showReactionDropdown by remember { mutableStateOf(false) }
    var searchActive by remember { mutableStateOf(false) }
    var showHeaderMenu by remember { mutableStateOf(false) }
    var showFilterMenu by remember { mutableStateOf(false) }
    var selectedFolder by remember { mutableStateOf<String?>(null) }
    var selectedSource by remember { mutableStateOf<String?>(null) } // package of the app whose shared notes are shown
    var showMoveDialog by remember { mutableStateOf(false) }
    var showRenameFolder by remember { mutableStateOf(false) }
    var showDisbandFolder by remember { mutableStateOf(false) }
    var viewerRef by remember { mutableStateOf<Pair<String, String>?>(null) } // noteId to mediaId
    var videoRef by remember { mutableStateOf<Pair<String, String>?>(null) } // noteId to mediaId
    val orderStore = remember { NoteOrderStore(context) }
    var manualOrder by remember { mutableStateOf(orderStore.load()) }
    val dragState = remember { NoteDragState() }
    val listState = rememberLazyListState()
    val gridState = rememberLazyStaggeredGridState()
    var newFolderToRename by remember { mutableStateOf<String?>(null) }
    val askAi = LocalAskAi.current
    // Answers from "Ask AI" can be handed to Haven the same way the selection toolbar does.
    val askHavenAction: ((String, String) -> Unit)? = onNavigateToHaven?.let { nav ->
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
    val askNoteSuggestions = listOf(
        "Summarize these notes",
        "What themes connect them?",
        "List every action item",
        "What did I write most recently?"
    )

    var isMultiSelectMode by remember { mutableStateOf(false) }
    var selectedNoteIds by remember { mutableStateOf(setOf<String>()) }
    var showSelectionMenu by remember { mutableStateOf(false) }

    // Registered before the selection handler below, so Back leaves selection mode first and only
    // then the folder.
    androidx.activity.compose.BackHandler(enabled = selectedFolder != null) {
        selectedFolder = null
    }

    androidx.activity.compose.BackHandler(enabled = isMultiSelectMode) {
        isMultiSelectMode = false
        selectedNoteIds = emptySet()
    }

    var showP2pDialog by remember { mutableStateOf(false) }
    var showCustomThemeDialog by remember { mutableStateOf(false) }
    var showBrainstorm by remember { mutableStateOf(false) }
    var showLiveCanvasDialog by remember { mutableStateOf(false) }
    var showAboutDialog by remember { mutableStateOf(false) }
    var isQuickVoiceRecording by remember { mutableStateOf(false) }
    var stopVoiceRecordingAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    var updateInfo by remember { mutableStateOf<UpdateInfo?>(null) }
    var showUpdateDialog by remember { mutableStateOf(false) }

    androidx.compose.runtime.LaunchedEffect(Unit) {
        UpdateManager.cleanupOldApks(context)
        val info = UpdateManager.checkForUpdates(context)
        if (info != null) {
            updateInfo = info
            // Offer it right away (a "Later" hides it for a day; a required update is always shown).
            if (UpdateManager.shouldPrompt(context, info)) showUpdateDialog = true
        }
    }

    // Camera & Video capture state & permission launchers
    var cameraCaptureUri by remember { mutableStateOf<Uri?>(null) }
    var videoCaptureUri by remember { mutableStateOf<Uri?>(null) }
    var showCameraMediaChooser by remember { mutableStateOf(false) }
    var showCapsuleAiActions by remember { mutableStateOf(false) }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        if (success && cameraCaptureUri != null) {
            scope.launch {
                val newNote = Note(title = "", bodyText = "")
                val saved = repository.attachImage(newNote, cameraCaptureUri!!)
                onNoteSelected(saved.id)
            }
        }
    }

    val videoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CaptureVideo()
    ) { success ->
        if (success && videoCaptureUri != null) {
            scope.launch {
                val newNote = Note(title = "", bodyText = "")
                val saved = repository.attachVideo(newNote, videoCaptureUri!!)
                onNoteSelected(saved.id)
            }
        }
    }

    fun launchPhotoCapture() {
        try {
            val photoFile = File(context.cacheDir, "cam_${System.currentTimeMillis()}.jpg")
            val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", photoFile)
            cameraCaptureUri = uri
            cameraLauncher.launch(uri)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    fun launchVideoCapture() {
        try {
            val videoFile = File(context.cacheDir, "vid_${System.currentTimeMillis()}.mp4")
            val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", videoFile)
            videoCaptureUri = uri
            videoLauncher.launch(uri)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            showCameraMediaChooser = true
        }
    }

    fun requestCameraAndCapture() {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            showCameraMediaChooser = true
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    // Audio mic permission launcher for quick voice note
    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            isQuickVoiceRecording = true
        }
    }

    fun requestMicAndRecord() {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            isQuickVoiceRecording = true
        } else {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    val allNotes by repository.allNotes.collectAsState(initial = emptyList())
    val activeNotes = remember(allNotes) { allNotes.filter { !it.deleted } }

    // Searching waits for a short pause in typing instead of scanning every note on each keystroke.
    var debouncedQuery by remember { mutableStateOf(searchQuery) }
    LaunchedEffect(searchQuery) {
        if (searchQuery.isBlank()) debouncedQuery = "" else {
            delay(180)
            debouncedQuery = searchQuery
        }
    }
    // Apps that notes were shared from. Built from the notes that exist, so an app disappears with its last note.
    val sourceApps = remember(activeNotes) {
        activeNotes.filter { !it.sourceApp.isNullOrBlank() }
            .groupBy { it.sourceApp!! }
            .entries.sortedByDescending { e -> e.value.maxOf { it.createdAt } }
            .map { it.key }
    }
    val showSourceIcons = com.mucephei.app.util.ShareSource.showIcons
    val activeSource = selectedSource?.takeIf { showSourceIcons && it in sourceApps }
    val filteredNotes = remember(activeNotes, debouncedQuery, selectedFilterTab, selectedReactionFilter, activeSource) {
        val baseFiltered = activeNotes.filter { note ->
            (activeSource == null || note.sourceApp == activeSource) && (
            debouncedQuery.isBlank() ||
                    note.title.contains(debouncedQuery, ignoreCase = true) ||
                    note.bodyText.contains(debouncedQuery, ignoreCase = true) ||
                    note.tagList.any { it.contains(debouncedQuery, ignoreCase = true) })
        }

        when (selectedFilterTab) {
            1 -> baseFiltered.filter { !it.isFinished } // Drafts
            2 -> baseFiltered.filter { it.isFinished }  // Done
            3 -> baseFiltered.filter { it.isFavorite }  // Favorites (🌸)
            4 -> baseFiltered.filter { note -> note.stickers.any { it.stickerType == selectedReactionFilter } } // Reaction filtered
            else -> baseFiltered
        }
    }

    val folderGroups = remember(activeNotes) { buildFolderGroups(activeNotes) }
    // A folder only exists while it has notes; if the open one empties out, fall back to the overview.
    val activeFolder = selectedFolder?.takeIf { f -> folderGroups.any { it.name.equals(f, ignoreCase = true) } }
    val inRootOverview = activeFolder == null && activeSource == null && selectedFilterTab == 0 && searchQuery.isBlank()
    val visibleNotes = remember(filteredNotes, activeFolder, inRootOverview, manualOrder) {
        when {
            activeFolder != null -> filteredNotes.filter { it.folder.equals(activeFolder, ignoreCase = true) }
            inRootOverview -> filteredNotes.filter { it.folder.isNullOrBlank() }
            else -> filteredNotes
        }.applyManualOrder(manualOrder)
    }
    val showFolderStacks = inRootOverview && folderGroups.isNotEmpty()

    val density = androidx.compose.ui.platform.LocalDensity.current
    val dragItems: () -> List<DragItem> = {
        if (isGridView) {
            gridState.layoutInfo.visibleItemsInfo.map {
                DragItem(
                    it.key as? String ?: "",
                    Offset(it.offset.x.toFloat(), it.offset.y.toFloat()),
                    Size(it.size.width.toFloat(), it.size.height.toFloat())
                )
            }
        } else {
            val padding = with(density) { 10.dp.toPx() }
            val info = listState.layoutInfo
            info.visibleItemsInfo.map {
                DragItem(
                    it.key as? String ?: "",
                    Offset(padding, it.offset.toFloat()),
                    Size(info.viewportSize.width - padding * 2, it.size.toFloat())
                )
            }
        }
    }

    fun uniqueFolderName(): String {
        val taken = folderGroups.map { it.name.lowercase() }.toSet()
        if ("new folder" !in taken) return "New folder"
        var n = 2
        while ("new folder $n" in taken) n++
        return "New folder $n"
    }

    fun handleDrop(dragged: List<String>, targetKey: String?, mode: DropMode) {
        if (targetKey == null || mode == DropMode.NONE) return
        scope.launch {
            when {
                targetKey.startsWith("folder:") -> {
                    val name = targetKey.removePrefix("folder:")
                    repository.moveToFolder(dragged, name)
                    Toast.makeText(context, "Moved to \"$name\"", Toast.LENGTH_SHORT).show()
                }
                mode == DropMode.MERGE -> {
                    val target = visibleNotes.firstOrNull { it.id == targetKey } ?: return@launch
                    val existing = target.folder?.takeIf { it.isNotBlank() }
                    val name = existing ?: uniqueFolderName()
                    repository.moveToFolder(dragged + targetKey, name)
                    if (existing == null) newFolderToRename = name
                    else Toast.makeText(context, "Moved to \"$name\"", Toast.LENGTH_SHORT).show()
                }
                else -> {
                    // Reorder: the dragged notes move together, keeping their relative order.
                    val ids = visibleNotes.map { it.id }
                    val moving = ids.filter { it in dragged }
                    val rest = ids.filter { it !in dragged }
                    val at = rest.indexOf(targetKey)
                    if (at < 0) return@launch
                    val insertAt = if (mode == DropMode.BEFORE) at else at + 1
                    val reordered = rest.take(insertAt) + moving + rest.drop(insertAt)
                    val merged = reordered + manualOrder.filter { it !in reordered }
                    orderStore.save(merged)
                    manualOrder = merged
                }
            }
            isMultiSelectMode = false
            selectedNoteIds = emptySet()
        }
    }

    // Scroll while a note is held near the top or bottom edge.
    LaunchedEffect(dragState.active) {
        while (dragState.active) {
            val viewport = if (isGridView) gridState.layoutInfo.viewportSize.height else listState.layoutInfo.viewportSize.height
            val zone = with(density) { 96.dp.toPx() }
            val y = dragState.pointer.y
            val delta = when {
                y < zone -> -((zone - y) / zone) * 26f
                y > viewport - zone -> ((y - (viewport - zone)) / zone) * 26f
                else -> 0f
            }
            if (delta != 0f) {
                if (isGridView) gridState.scrollBy(delta) else listState.scrollBy(delta)
            }
            delay(16)
        }
    }

    newFolderToRename?.let { auto ->
        TextInputDialog(
            title = "Name your folder",
            label = "Folder name",
            initial = auto,
            confirmLabel = "Save",
            onConfirm = { newName ->
                scope.launch {
                    if (!newName.equals(auto, ignoreCase = false)) repository.renameFolder(auto, newName)
                }
                newFolderToRename = null
            },
            onDismiss = { newFolderToRename = null }
        )
    }

    viewerRef?.let { (noteId, mediaId) ->
        val viewerNote = activeNotes.firstOrNull { it.id == noteId }
        val viewerImages = viewerNote?.media.orEmpty().filter {
            it.type == com.mucephei.app.data.model.MediaItemType.PHOTO ||
                it.type == com.mucephei.app.data.model.MediaItemType.DRAWING
        }
        if (viewerNote == null || viewerImages.isEmpty()) {
            SideEffect { viewerRef = null }
        } else {
            GlassPhotoViewer(
                images = viewerImages,
                startIndex = viewerImages.indexOfFirst { it.id == mediaId }.coerceAtLeast(0),
                onDismiss = { viewerRef = null },
                onRemove = { m ->
                    scope.launch {
                        repository.saveNoteQuietly(viewerNote.copy(media = viewerNote.media.filterNot { it.id == m.id }))
                    }
                },
                onReplace = { old, new ->
                    scope.launch {
                        repository.saveNoteQuietly(
                            viewerNote.copy(media = viewerNote.media.map { if (it.id == old.id) new else it })
                        )
                    }
                }
            )
        }
    }

    videoRef?.let { (noteId, mediaId) ->
        val videoNote = activeNotes.firstOrNull { it.id == noteId }
        val video = videoNote?.media?.firstOrNull { it.id == mediaId }
        if (videoNote == null || video == null) {
            SideEffect { videoRef = null }
        } else {
            VideoPlayerDialog(
                mediaItem = video,
                onDismiss = { videoRef = null },
                onRemove = {
                    scope.launch {
                        repository.saveNoteQuietly(videoNote.copy(media = videoNote.media.filterNot { it.id == video.id }))
                    }
                    videoRef = null
                }
            )
        }
    }

    if (showMoveDialog) {
        MoveToFolderDialog(
            folders = folderGroups.map { it.name },
            currentFolder = null,
            onSelect = { f ->
                // Take the ids now: the lines below clear the selection before the coroutine would run.
                val idsToMove = selectedNoteIds.toList()
                scope.launch { repository.moveToFolder(idsToMove, f) }
                showMoveDialog = false
                isMultiSelectMode = false
                selectedNoteIds = emptySet()
            },
            onDismiss = { showMoveDialog = false }
        )
    }

    if (showRenameFolder && activeFolder != null) {
        TextInputDialog(
            title = "Rename folder",
            label = "Folder name",
            initial = activeFolder,
            onConfirm = { newName ->
                scope.launch {
                    repository.renameFolder(activeFolder, newName)
                    selectedFolder = newName
                }
                showRenameFolder = false
            },
            onDismiss = { showRenameFolder = false }
        )
    }

    if (showDisbandFolder && activeFolder != null) {
        GlassConfirmDialog(
            title = "Disband \"$activeFolder\"?",
            message = "The notes stay in your journal; only the folder is removed.",
            confirmLabel = "Disband",
            onConfirm = {
                scope.launch { repository.disbandFolder(activeFolder) }
                selectedFolder = null
                showDisbandFolder = false
            },
            onDismiss = { showDisbandFolder = false }
        )
    }

    if (showAboutDialog) {
        AboutDialog(onDismiss = { showAboutDialog = false })
    }

    androidx.activity.compose.BackHandler(enabled = showCameraMediaChooser) {
        showCameraMediaChooser = false
    }

    if (showCapsuleAiActions) {
        val aiTargets = activeNotes.filter { it.id in selectedNoteIds }
        NoteAiActionsDialog(
            notes = aiTargets,
            scopeLabel = if (aiTargets.size == 1) "Note \u00B7 ${aiTargets.first().title.ifBlank { "Untitled" }}"
            else "${aiTargets.size} selected notes",
            onApply = { apply ->
                scope.launch {
                    when (apply) {
                        is NoteAiApply.AddTags -> apply.tagsByNote.forEach { (id, tags) ->
                            activeNotes.find { it.id == id }?.let { n ->
                                repository.saveNote(n.copy(tags = (n.tagList + tags).distinct()))
                            }
                        }
                        is NoteAiApply.SaveAsNewNote ->
                            repository.saveNote(Note(title = apply.title, bodyText = apply.body, folder = com.mucephei.app.data.model.HAVEN_AI_FOLDER))
                        is NoteAiApply.ReplaceBody -> aiTargets.singleOrNull()?.let {
                            repository.saveNote(it.copy(bodyText = apply.text))
                        }
                        is NoteAiApply.AppendBody -> aiTargets.singleOrNull()?.let {
                            val sep = if (it.bodyText.isBlank()) "" else "\n\n"
                            repository.saveNote(it.copy(bodyText = it.bodyText + sep + apply.text))
                        }
                        is NoteAiApply.SetTitle -> aiTargets.singleOrNull()?.let {
                            repository.saveNote(it.copy(title = apply.text))
                        }
                        is NoteAiApply.InsertAtCursor -> Unit // only offered inside a note
                    }
                    Toast.makeText(context, "Done", Toast.LENGTH_SHORT).show()
                }
            },
            onDismiss = { showCapsuleAiActions = false }
        )
    }

    if (showP2pDialog) {
        P2pSyncDialog(
            p2pEngine = p2pEngine,
            onDismiss = { showP2pDialog = false },
            notes = activeNotes,
            onSetShared = { note, shared ->
                scope.launch { repository.saveNote(note.copy(isPrivate = !shared)) }
            },
            onOpenLiveCanvas = { showLiveCanvasDialog = true }
        )
    }

    if (showBrainstorm) {
        com.mucephei.app.ui.components.BrainstormDialog(onDismiss = { showBrainstorm = false })
    }

    if (showCustomThemeDialog) {
        CustomThemeDialog(
            currentPreset = currentPreset,
            currentWallpaperUri = currentWallpaperUri,
            currentBlurRadius = currentBlurRadius,
            currentWallpaperAlpha = currentWallpaperAlpha,
            currentVectorOpacity = currentVectorOpacity,
            isHideVectors = isHideVectors,
            isAutoNightMode = isAutoNightMode,
            currentFontScale = fontScale,
            isGlassifyEnabled = isGlassifyEnabled,
            onThemeExtracted = { theme ->
                onCustomThemeExtracted(theme)
                showCustomThemeDialog = false
            },
            onPresetSelected = { preset ->
                onPresetSelected(preset)
                showCustomThemeDialog = false
            },
            onWallpaperChanged = onWallpaperChanged,
            onWallpaperAlphaChanged = onWallpaperAlphaChanged,
            onVectorOpacityChanged = onVectorOpacityChanged,
            onHideVectorsToggled = onHideVectorsToggled,
            onAutoNightModeToggled = onAutoNightModeToggled,
            onFontScaleChanged = onFontScaleChanged,
            onGlassifyToggled = onGlassifyToggled,
            onDismiss = { showCustomThemeDialog = false }
        )
    }

    if (showLiveCanvasDialog) {
        LiveCollaborativeCanvasDialog(
            p2pEngine = p2pEngine,
            onSaveDrawing = { bitmap ->
                scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                    val dir = java.io.File(context.filesDir, "mucephei_drawings").apply { mkdirs() }
                    val file = java.io.File(dir, "live_${System.currentTimeMillis()}.png")
                    java.io.FileOutputStream(file).use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
                    bitmap.recycle()
                    repository.saveNote(
                        Note(
                            title = "Live sketch",
                            bodyText = "",
                            media = listOf(
                                com.mucephei.app.data.model.MediaItem(
                                    type = com.mucephei.app.data.model.MediaItemType.DRAWING,
                                    uri = file.absolutePath,
                                    metadata = com.mucephei.app.data.model.MediaMetadata(title = "Live sketch", fileName = file.name)
                                )
                            )
                        )
                    )
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                        Toast.makeText(context, "Saved to a new note", Toast.LENGTH_SHORT).show()
                    }
                }
            },
            onDismiss = { showLiveCanvasDialog = false }
        )
    }

    if (showUpdateDialog && updateInfo != null) {
        UpdateAvailableDialog(
            updateInfo = updateInfo!!,
            forced = UpdateManager.isForced(context, updateInfo!!),
            onDismiss = {
                UpdateManager.snooze(context, updateInfo!!)
                showUpdateDialog = false
            }
        )
    }

    Scaffold(
        modifier = Modifier.fillMaxSize().preferredHighestRefreshRate(),
        topBar = {
            if (!isMultiSelectMode) {
                CapsuleHeader(
                    onTitleClick = { showAboutDialog = true },
                    showLiveCanvas = syncState.isLinked,
                    onLiveCanvasClick = { showLiveCanvasDialog = true },
                    sourceApps = if (showSourceIcons) sourceApps else emptyList(),
                    selectedSource = activeSource,
                    onSourceClick = { pkg ->
                        // Tap an app to see what came from it; tap it again to go back.
                        selectedSource = if (activeSource == pkg) null else pkg
                        selectedFolder = null
                        selectedFilterTab = 0
                    },
                    filterLabel = activeFolder ?: activeSource?.let { com.mucephei.app.util.ShareSource.label(context, it) } ?: when (selectedFilterTab) {
                        0 -> "All Notes"
                        1 -> "Drafts"
                        2 -> "Done"
                        3 -> "Favorites"
                        else -> "${REACTION_OPTIONS.find { it.stickerType == selectedReactionFilter }?.emoji ?: ""} Reactions".trim()
                    },
                    filterIcon = if (activeFolder != null) Icons.Rounded.Folder else null,
                    onFilterClick = { showFilterMenu = true },
                    onMenuClick = { showHeaderMenu = true },
                    onSearchClick = { searchActive = true },
                    searchActive = searchActive,
                    searchQuery = searchQuery,
                    onSearchQueryChange = { searchQuery = it },
                    onSearchClose = {
                        searchQuery = ""
                        searchActive = false
                    },
                    menuDropdown = {
                        DropdownMenu(
                            expanded = showHeaderMenu,
                            onDismissRequest = { showHeaderMenu = false }
                        ) {
                            if (updateInfo != null) {
                                DropdownMenuItem(
                                    text = { Text("Update available") },
                                    leadingIcon = { Icon(Icons.Rounded.SystemUpdate, contentDescription = null, tint = Color(0xFFE76F51)) },
                                    onClick = { showHeaderMenu = false; showUpdateDialog = true }
                                )
                            }
                            if (syncState.isLinked) {
                                DropdownMenuItem(
                                    text = { Text("Live canvas") },
                                    leadingIcon = { Icon(Icons.Rounded.Brush, contentDescription = null, tint = Color(0xFF2A9D8F)) },
                                    onClick = { showHeaderMenu = false; showLiveCanvasDialog = true }
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("Sync") },
                                leadingIcon = { Icon(Icons.Rounded.Sync, contentDescription = null) },
                                onClick = { showHeaderMenu = false; showP2pDialog = true }
                            )
                            DropdownMenuItem(
                                text = { Text(if (isGridView) "List" else "Grid") },
                                leadingIcon = {
                                    Icon(
                                        if (isGridView) Icons.AutoMirrored.Rounded.ViewList else Icons.Rounded.GridView,
                                        contentDescription = null
                                    )
                                },
                                onClick = { showHeaderMenu = false; onGridViewToggled(!isGridView) }
                            )
                            DropdownMenuItem(
                                text = { Text("Ask AI") },
                                leadingIcon = { Icon(AppIcons.Sparkles, contentDescription = null) },
                                onClick = {
                                    showHeaderMenu = false
                                    askAi?.open(
                                        AskAiRequest(
                                            sourceLabel = "${activeNotes.size} notes",
                                            loader = {
                                                activeNotes.map { AskAiDocument(it.title.ifBlank { "Untitled" }, stripInlineImageTokens(it.bodyText)) }
                                            },
                                            suggestions = askNoteSuggestions,
                                            onHavenAction = askHavenAction
                                        )
                                    )
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Settings") },
                                leadingIcon = { Icon(Icons.Rounded.Settings, contentDescription = null) },
                                onClick = { showHeaderMenu = false; showCustomThemeDialog = true }
                            )
                        }
                    },
                    filterDropdown = {
                        DropdownMenu(
                            expanded = showFilterMenu,
                            onDismissRequest = { showFilterMenu = false }
                        ) {
                            listOf("All Notes", "Drafts", "Done", "Favorites").forEachIndexed { index, label ->
                                DropdownMenuItem(
                                    text = { Text(label) },
                                    onClick = {
                                        selectedFilterTab = index
                                        selectedSource = null
                                        selectedFolder = null
                                        showReactionDropdown = false
                                        showFilterMenu = false
                                    }
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("Reactions…") },
                                onClick = {
                                    selectedFilterTab = 4
                                    selectedSource = null
                                    selectedFolder = null
                                    showReactionDropdown = true
                                    showFilterMenu = false
                                }
                            )
                            folderGroups.forEach { g ->
                                DropdownMenuItem(
                                    text = { Text("${g.name} (${g.notes.size})") },
                                    leadingIcon = { Icon(Icons.Rounded.Folder, contentDescription = null) },
                                    onClick = {
                                        selectedFolder = g.name
                                        selectedSource = null
                                        selectedFilterTab = 0
                                        showReactionDropdown = false
                                        showFilterMenu = false
                                    }
                                )
                            }
                            if (activeFolder != null) {
                                DropdownMenuItem(
                                    text = { Text("Rename folder") },
                                    onClick = {
                                        showFilterMenu = false
                                        showRenameFolder = true
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Disband folder") },
                                    onClick = {
                                        showFilterMenu = false
                                        showDisbandFolder = true
                                    }
                                )
                            }
                        }
                    }
                )
            } else {
            TopAppBar(
                title = {
                    if (isMultiSelectMode) {
                        Text(
                            text = "${selectedNoteIds.size} Selected",
                            style = HandwritingTypography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    } else {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { showAboutDialog = true }
                                .padding(horizontal = 4.dp, vertical = 2.dp)
                        ) {
                            GarnetStarIcon(size = 32.dp, primaryColor = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "MuCephei",
                                style = HandwritingTypography.displayMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                },
                navigationIcon = {
                    if (isMultiSelectMode) {
                        Box(modifier = Modifier.padding(start = 8.dp)) {
                            ThemedActionButton(
                                onClick = {
                                    isMultiSelectMode = false
                                    selectedNoteIds = emptySet()
                                },
                                icon = Icons.Rounded.Clear,
                                contentDescription = "Close Selection",
                                tint = MaterialTheme.colorScheme.onSurface,
                                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                            )
                        }
                    }
                },
                actions = {
                    if (isMultiSelectMode) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(end = 12.dp)
                        ) {
                            // Move selected notes into a folder
                            ThemedActionButton(
                                onClick = { showMoveDialog = true },
                                icon = Icons.Rounded.Folder,
                                contentDescription = "Move to folder",
                                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                            )

                            // Ask AI about the selected notes
                            ThemedActionButton(
                                onClick = {
                                    val chosen = activeNotes.filter { it.id in selectedNoteIds }
                                    askAi?.open(
                                        AskAiRequest(
                                            sourceLabel = if (chosen.size == 1) "Note \u00B7 ${chosen.first().title.ifBlank { "Untitled" }}"
                                            else "${chosen.size} selected notes",
                                            loader = {
                                                chosen.map { AskAiDocument(it.title.ifBlank { "Untitled" }, stripInlineImageTokens(it.bodyText)) }
                                            },
                                            suggestions = askNoteSuggestions,
                                            onHavenAction = askHavenAction
                                        )
                                    )
                                },
                                icon = AppIcons.Sparkles,
                                contentDescription = "Ask AI",
                                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                            )

                            // Quick Pin Action
                            ThemedActionButton(
                                onClick = {
                                    scope.launch {
                                        selectedNoteIds.forEach { id ->
                                            activeNotes.find { it.id == id }?.let { n ->
                                                repository.saveNote(n.copy(isPinned = !n.isPinned))
                                            }
                                        }
                                    }
                                },
                                icon = Icons.Rounded.PushPin,
                                contentDescription = "Pin / Unpin Selected",
                                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                            )

                            // Quick Delete Action
                            ThemedActionButton(
                                onClick = {
                                    scope.launch {
                                        selectedNoteIds.forEach { id ->
                                            repository.softDeleteNote(id)
                                        }
                                        isMultiSelectMode = false
                                        selectedNoteIds = emptySet()
                                    }
                                },
                                icon = Icons.Rounded.Delete,
                                contentDescription = "Delete Selected",
                                tint = Color.Red,
                                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                            )

                            // Three-Dots MoreVert Dropdown Menu
                            Box {
                                ThemedActionButton(
                                    onClick = { showSelectionMenu = true },
                                    icon = Icons.Rounded.MoreVert,
                                    contentDescription = "More Options",
                                    tint = MaterialTheme.colorScheme.primary,
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                                )
                                DropdownMenu(
                                    expanded = showSelectionMenu,
                                    onDismissRequest = { showSelectionMenu = false }
                                ) {
                                    DropdownMenuItem(
                                        text = { Text(if (selectedNoteIds.size == activeNotes.size) "Deselect All" else "Select All") },
                                        onClick = {
                                            showSelectionMenu = false
                                            selectedNoteIds = if (selectedNoteIds.size == activeNotes.size) {
                                                emptySet()
                                            } else {
                                                activeNotes.map { it.id }.toSet()
                                            }
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Favorite / Unfavorite") },
                                        onClick = {
                                            showSelectionMenu = false
                                            scope.launch {
                                                selectedNoteIds.forEach { id ->
                                                    activeNotes.find { it.id == id }?.let { n ->
                                                        repository.saveNote(n.copy(isFavorite = !n.isFavorite))
                                                    }
                                                }
                                            }
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Toggle Public / Private") },
                                        onClick = {
                                            showSelectionMenu = false
                                            scope.launch {
                                                selectedNoteIds.forEach { id ->
                                                    activeNotes.find { it.id == id }?.let { n ->
                                                        repository.saveNote(n.copy(isPrivate = !n.isPrivate))
                                                    }
                                                }
                                            }
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Share Selected") },
                                        onClick = {
                                            showSelectionMenu = false
                                            val notesToShare = activeNotes.filter { selectedNoteIds.contains(it.id) }
                                            val combined = notesToShare.joinToString("\n\n---\n\n") { "${it.title}\n\n${stripInlineImageTokens(it.bodyText)}" }
                                            val sendIntent = Intent().apply {
                                                action = Intent.ACTION_SEND
                                                putExtra(Intent.EXTRA_TEXT, combined)
                                                type = "text/plain"
                                            }
                                            context.startActivity(Intent.createChooser(sendIntent, null))
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Copy Full Text") },
                                        onClick = {
                                            showSelectionMenu = false
                                            val notesToCopy = activeNotes.filter { selectedNoteIds.contains(it.id) }
                                            val combined = notesToCopy.joinToString("\n\n---\n\n") { "${it.title}\n\n${stripInlineImageTokens(it.bodyText)}" }
                                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                            val clip = android.content.ClipData.newPlainText("Notes Content", combined)
                                            clipboard.setPrimaryClip(clip)
                                            Toast.makeText(context, "${notesToCopy.size} notes copied", Toast.LENGTH_SHORT).show()
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Analyze with AI Haven") },
                                        onClick = {
                                            showSelectionMenu = false
                                            val notesToAnalyze = activeNotes.filter { selectedNoteIds.contains(it.id) }
                                            val combined = notesToAnalyze.joinToString("\n\n---\n\n") { "${it.title}\n\n${stripInlineImageTokens(it.bodyText)}" }
                                            val request = HavenRequest.AnalyzeNote(
                                                title = "${notesToAnalyze.size} Selected Notes",
                                                bodyText = combined
                                            )
                                            onNavigateToHaven?.invoke(request)
                                        }
                                    )

                                }
                            }
                        }
                    } else {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(end = 12.dp)
                        ) {
                            // Update Available Button (Appears only when an update is available)
                            if (updateInfo != null) {
                                ThemedActionButton(
                                    onClick = { showUpdateDialog = true },
                                    icon = Icons.Rounded.SystemUpdate,
                                    contentDescription = "Update Available",
                                    tint = Color(0xFFE76F51),
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                                )
                            }

                            // Live Collaborative Canvas Button (Appears only when P2P session is established)
                            if (syncState.isLinked) {
                                ThemedActionButton(
                                    onClick = { showLiveCanvasDialog = true },
                                    icon = Icons.Rounded.Brush,
                                    contentDescription = "Live Collaborative Canvas",
                                    tint = Color(0xFF2A9D8F),
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                                )
                            }

                            // Grid / List View Mode Toggle
                            ThemedActionButton(
                                onClick = { onGridViewToggled(!isGridView) },
                                icon = if (isGridView) Icons.AutoMirrored.Rounded.ViewList else Icons.Rounded.GridView,
                                contentDescription = if (isGridView) "List View" else "Grid View",
                                tint = MaterialTheme.colorScheme.primary,
                                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                            )

                            // P2P Co-Op Sync Trigger
                            ThemedActionButton(
                                onClick = { showP2pDialog = true },
                                icon = Icons.Rounded.Sync,
                                contentDescription = "P2P Mesh",
                                tint = MaterialTheme.colorScheme.primary,
                                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                            )

                            // Settings & Theme Studio Launcher
                            ThemedActionButton(
                                onClick = { showCustomThemeDialog = true },
                                icon = Icons.Rounded.Settings,
                                contentDescription = "Settings",
                                tint = MaterialTheme.colorScheme.primary,
                                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent
                )
            )
            }
        },
        containerColor = Color.Transparent
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 8.dp)
        ) {
            // Reaction filter picker (opened from the "All Notes" dropdown)
            if (showReactionDropdown) {
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (LocalGlassTheme.current.enabled) 0.7f else 1f))
                        .padding(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    REACTION_OPTIONS.forEach { opt ->
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable {
                                    selectedReactionFilter = opt.stickerType
                                    selectedFilterTab = 4
                                    showReactionDropdown = false
                                }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text(text = opt.emoji, fontSize = 22.sp)
                        }
                    }
                }
            }

            // Quick Voice Recording Widget Modal/Bar if active
            if (isQuickVoiceRecording) {
                Spacer(modifier = Modifier.height(4.dp))
                VoiceRecorderWidget(
                    onRecordingComplete = { audioItem ->
                        scope.launch {
                            val newNote = Note(
                                title = "",
                                bodyText = "",
                                media = listOf(audioItem)
                            )
                            repository.saveNote(newNote)
                            onNoteSelected(newNote.id)
                            isQuickVoiceRecording = false
                            stopVoiceRecordingAction = null
                        }
                    },
                    onCancel = {
                        isQuickVoiceRecording = false
                        stopVoiceRecordingAction = null
                    },
                    onStopReady = { stopAction ->
                        stopVoiceRecordingAction = stopAction
                    }
                )
                Spacer(modifier = Modifier.height(8.dp))
            }

            // Main Feed Area (Grid or List)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                if (visibleNotes.isEmpty() && !showFolderStacks) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = if (searchQuery.isNotBlank()) "No memories found for \"$searchQuery\".\nTap the feather to create this note instantly." else "No memories found.\nTap the feather to begin a quiet entry.",
                                style = HandwritingTypography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                            )
                        }
                    }
                } else if (isGridView) {
                    // Staggered Grid View Sorting Mode (fixes irregular spacing)
                    LazyVerticalStaggeredGrid(
                        state = gridState,
                        columns = StaggeredGridCells.Fixed(2),
                        modifier = Modifier
                            .fillMaxSize()
                            .noteDragReorder(
                                state = dragState,
                                items = dragItems,
                                isNote = { !it.startsWith("folder:") },
                                onStart = { key ->
                                    if (!isMultiSelectMode || key !in selectedNoteIds) {
                                        isMultiSelectMode = true
                                        selectedNoteIds = selectedNoteIds + key
                                    }
                                    visibleNotes.map { it.id }.filter { it in selectedNoteIds }
                                },
                                onDrop = { ids, target, mode -> handleDrop(ids, target, mode) }
                            ),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalItemSpacing = 10.dp,
                        contentPadding = PaddingValues(start = 10.dp, end = 10.dp, top = 8.dp, bottom = 140.dp)
                    ) {
                        if (showFolderStacks) {
                            items(
                                items = folderGroups,
                                key = { "folder:" + it.name },
                                span = { StaggeredGridItemSpan.FullLine }
                            ) { g ->
                                FolderStackCard(group = g, onClick = { selectedFolder = g.name })
                            }
                        }
                        items(
                            items = visibleNotes,
                            key = { it.id }
                        ) { note ->
                            NoteFeedCard(
                                note = note,
                                compact = isGridView,
                                onPhotoClick = { m -> viewerRef = note.id to m.id },
                                onVideoClick = { m -> videoRef = note.id to m.id },
                                onTagClick = { tag ->
                                    searchQuery = tag
                                    searchActive = true
                                },
                                onBodyChange = { newBody ->
                                    scope.launch {
                                        repository.saveNoteQuietly(note.copy(bodyText = newBody))
                                    }
                                },
                                onAnalyze = if (searchActive && onNavigateToHaven != null) {
                                    {
                                        onNavigateToHaven.invoke(
                                            HavenRequest.AnalyzeNote(
                                                title = note.title.ifBlank { "Untitled Note" },
                                                bodyText = stripInlineImageTokens(note.bodyText)
                                            )
                                        )
                                    }
                                } else null,
                                isSelected = selectedNoteIds.contains(note.id),
                                isMultiSelectMode = isMultiSelectMode,
                                onClick = { onNoteSelected(note.id) },
                                onToggleSelect = {
                                    selectedNoteIds = if (selectedNoteIds.contains(note.id)) {
                                        selectedNoteIds - note.id
                                    } else {
                                        selectedNoteIds + note.id
                                    }
                                },
                                onReactNote = { stickerType, clickPosition ->
                                    scope.launch {
                                        val newReaction = ReactionSticker(
                                            stickerType = stickerType,
                                            position = clickPosition,
                                            placedBy = "User"
                                        )
                                        val updatedNote = note.copy(stickers = note.stickers + newReaction)
                                        repository.saveNote(updatedNote)
                                    }
                                },
                                onPinToggled = { pinned ->
                                    scope.launch {
                                        val updatedNote = note.copy(isPinned = pinned)
                                        repository.saveNote(updatedNote)
                                    }
                                },
                                onFavoriteToggled = { favorite ->
                                    scope.launch {
                                        val updatedNote = note.copy(isFavorite = favorite)
                                        repository.saveNote(updatedNote)
                                    }
                                },
                                onPrivacyToggled = { private ->
                                    scope.launch {
                                        val updatedNote = note.copy(isPrivate = private)
                                        repository.saveNote(updatedNote)
                                    }
                                },
                                onShare = {
                                    val sendIntent = Intent().apply {
                                        action = Intent.ACTION_SEND
                                        putExtra(Intent.EXTRA_TEXT, "${note.title}\n\n${stripInlineImageTokens(note.bodyText)}")
                                        type = "text/plain"
                                    }
                                    context.startActivity(Intent.createChooser(sendIntent, null))
                                },
                                onCopyContent = {
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                    val clip = android.content.ClipData.newPlainText("Note Content", "${note.title}\n\n${stripInlineImageTokens(note.bodyText)}")
                                    clipboard.setPrimaryClip(clip)
                                    Toast.makeText(context, "Note copied to clipboard", Toast.LENGTH_SHORT).show()
                                },
                                onSelectMultiple = {
                                    isMultiSelectMode = true
                                    selectedNoteIds = setOf(note.id)
                                },
                                onDelete = {
                                    scope.launch {
                                        repository.softDeleteNote(note.id)
                                    }
                                }
                            )
                        }
                    }
                } else {
                    // List View Sorting Mode
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .noteDragReorder(
                                state = dragState,
                                items = dragItems,
                                isNote = { !it.startsWith("folder:") },
                                onStart = { key ->
                                    if (!isMultiSelectMode || key !in selectedNoteIds) {
                                        isMultiSelectMode = true
                                        selectedNoteIds = selectedNoteIds + key
                                    }
                                    visibleNotes.map { it.id }.filter { it in selectedNoteIds }
                                },
                                onDrop = { ids, target, mode -> handleDrop(ids, target, mode) }
                            ),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        contentPadding = PaddingValues(start = 10.dp, end = 10.dp, top = 8.dp, bottom = 140.dp)
                    ) {
                        if (showFolderStacks) {
                            items(
                                items = folderGroups,
                                key = { "folder:" + it.name }
                            ) { g ->
                                FolderStackCard(group = g, onClick = { selectedFolder = g.name })
                            }
                        }
                        items(
                            items = visibleNotes,
                            key = { it.id },
                            contentType = { "NoteCard" }
                        ) { note ->
                            NoteFeedCard(
                                note = note,
                                compact = isGridView,
                                onPhotoClick = { m -> viewerRef = note.id to m.id },
                                onVideoClick = { m -> videoRef = note.id to m.id },
                                onTagClick = { tag ->
                                    searchQuery = tag
                                    searchActive = true
                                },
                                onBodyChange = { newBody ->
                                    scope.launch {
                                        repository.saveNoteQuietly(note.copy(bodyText = newBody))
                                    }
                                },
                                onAnalyze = if (searchActive && onNavigateToHaven != null) {
                                    {
                                        onNavigateToHaven.invoke(
                                            HavenRequest.AnalyzeNote(
                                                title = note.title.ifBlank { "Untitled Note" },
                                                bodyText = stripInlineImageTokens(note.bodyText)
                                            )
                                        )
                                    }
                                } else null,
                                isSelected = selectedNoteIds.contains(note.id),
                                isMultiSelectMode = isMultiSelectMode,
                                onClick = { onNoteSelected(note.id) },
                                onToggleSelect = {
                                    selectedNoteIds = if (selectedNoteIds.contains(note.id)) {
                                        selectedNoteIds - note.id
                                    } else {
                                        selectedNoteIds + note.id
                                    }
                                },
                                onReactNote = { stickerType, clickPosition ->
                                    scope.launch {
                                        val newReaction = ReactionSticker(
                                            stickerType = stickerType,
                                            position = clickPosition,
                                            placedBy = "User"
                                        )
                                        val updatedNote = note.copy(stickers = note.stickers + newReaction)
                                        repository.saveNote(updatedNote)
                                    }
                                },
                                onPinToggled = { pinned ->
                                    scope.launch {
                                        val updatedNote = note.copy(isPinned = pinned)
                                        repository.saveNote(updatedNote)
                                    }
                                },
                                onFavoriteToggled = { favorite ->
                                    scope.launch {
                                        val updatedNote = note.copy(isFavorite = favorite)
                                        repository.saveNote(updatedNote)
                                    }
                                },
                                onPrivacyToggled = { private ->
                                    scope.launch {
                                        val updatedNote = note.copy(isPrivate = private)
                                        repository.saveNote(updatedNote)
                                    }
                                },
                                onShare = {
                                    val sendIntent = Intent().apply {
                                        action = Intent.ACTION_SEND
                                        putExtra(Intent.EXTRA_TEXT, "${note.title}\n\n${stripInlineImageTokens(note.bodyText)}")
                                        type = "text/plain"
                                    }
                                    context.startActivity(Intent.createChooser(sendIntent, null))
                                },
                                onCopyContent = {
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                    val clip = android.content.ClipData.newPlainText("Note Content", "${note.title}\n\n${stripInlineImageTokens(note.bodyText)}")
                                    clipboard.setPrimaryClip(clip)
                                    Toast.makeText(context, "Note copied to clipboard", Toast.LENGTH_SHORT).show()
                                },
                                onSelectMultiple = {
                                    isMultiSelectMode = true
                                    selectedNoteIds = setOf(note.id)
                                },
                                onDelete = {
                                    scope.launch {
                                        repository.softDeleteNote(note.id)
                                    }
                                }
                            )
                        }
                    }
                }

                NoteDragOverlay(
                    state = dragState,
                    items = dragItems,
                    titleOf = { id -> visibleNotes.firstOrNull { it.id == id }?.title ?: "" },
                    accent = glassAccent()
                )

                // Tap anywhere outside the Photo / Video pill to dismiss it.
                if (showCameraMediaChooser) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clickable(
                                indication = null,
                                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
                            ) { showCameraMediaChooser = false }
                    )
                }

                // Floating AI buttons: "AI Actions" enhances the selected notes, "Ask AI" asks about
                // the selection (or about every note when nothing is selected).
                MovableFloating(
                    prefsKey = "capsule_ai",
                    alignment = Alignment.BottomStart,
                    basePadding = androidx.compose.foundation.layout.PaddingValues(start = 14.dp, bottom = 24.dp)
                ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AiActionsButton(
                        visible = !isMultiSelectMode || selectedNoteIds.isNotEmpty(),
                        onClick = {
                            if (selectedNoteIds.isEmpty()) {
                                isMultiSelectMode = true
                                Toast.makeText(context, "Select the notes to enhance, then tap AI Actions", Toast.LENGTH_LONG).show()
                            } else {
                                showCapsuleAiActions = true
                            }
                        }
                    )
                    com.mucephei.app.ui.screens.oasis.OasisAskAiButton(
                        visible = askAi != null,
                        onClick = {
                            val chosen = if (selectedNoteIds.isEmpty()) activeNotes else activeNotes.filter { it.id in selectedNoteIds }
                            askAi?.open(
                                AskAiRequest(
                                    sourceLabel = when {
                                        selectedNoteIds.isEmpty() -> "${chosen.size} notes"
                                        chosen.size == 1 -> "Note \u00B7 ${chosen.first().title.ifBlank { "Untitled" }}"
                                        else -> "${chosen.size} selected notes"
                                    },
                                    loader = { chosen.map { AskAiDocument(it.title.ifBlank { "Untitled" }, stripInlineImageTokens(it.bodyText)) } },
                                    suggestions = askNoteSuggestions,
                                    onHavenAction = askHavenAction
                                )
                            )
                        }
                    )
                }
                }

                CapsuleFabCluster(
                    onBrainstorm = { showBrainstorm = true },
                    captureMenuOpen = showCameraMediaChooser,
                    onCapturePhoto = {
                        showCameraMediaChooser = false
                        launchPhotoCapture()
                    },
                    onCaptureVideo = {
                        showCameraMediaChooser = false
                        launchVideoCapture()
                    },
                    isRecording = isQuickVoiceRecording,
                    onMic = {
                        if (isQuickVoiceRecording) {
                            stopVoiceRecordingAction?.invoke()
                        } else {
                            requestMicAndRecord()
                        }
                    },
                    onCamera = {
                        if (showCameraMediaChooser) showCameraMediaChooser = false else requestCameraAndCapture()
                    },
                    onCreate = {
                        scope.launch {
                            if (searchQuery.isNotBlank() && filteredNotes.isEmpty()) {
                                val newNote = Note(title = searchQuery.trim(), bodyText = "")
                                repository.saveNote(newNote)
                                onNoteSelected(newNote.id)
                            } else {
                                repository.pendingNewNoteFolder = activeFolder
                                onCreateNewNote()
                            }
                        }
                    },
                    modifier = Modifier.align(Alignment.BottomEnd)
                )
            }
        }
    }
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun CapsulePreview() {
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
        Capsule(
            repository = repo,
            p2pEngine = p2p,
            onNoteSelected = {},
            onCreateNewNote = {},
            onOpenBackupDialog = {},
            onCustomThemeExtracted = {}
        )
    }
}



package com.mucephei.app.ui.components

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.foundation.background
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.HistoryEdu
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mucephei.app.theme.GlassDisplayTitle
import com.mucephei.app.theme.HandwritingTypography
import com.mucephei.app.theme.LocalGlassTheme
import com.mucephei.app.theme.glassPill
import com.mucephei.app.theme.glowingBorder
import com.mucephei.app.theme.glowingFabAura

/** Round glass button used for the quick-capture actions. */
@Composable
fun GlassIconButton(
    onClick: () -> Unit,
    icon: ImageVector,
    contentDescription: String,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    glowTint: Color? = null,
    solidContainer: Color? = null
) {
    Box(
        modifier = modifier
            .size(size)
            .then(
                if (solidContainer != null) Modifier.background(solidContainer, CircleShape)
                else Modifier.glassPill(cornerRadius = size / 2, emphasis = 0.7f, tint = glowTint)
            )
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(size * 0.46f)
        )
    }
}

/**
 * Large "MuCephei Notes" header with a menu button, a search button and an "All Notes" filter
 * dropdown. While [searchActive] the title and filter are replaced by a glass search field.
 *
 * [menuDropdown] and [filterDropdown] are rendered inside the Box that anchors the popup, so
 * callers just put a DropdownMenu in them.
 */
@Composable
fun CapsuleHeader(
    filterLabel: String,
    onFilterClick: () -> Unit,
    onMenuClick: () -> Unit,
    onSearchClick: () -> Unit,
    searchActive: Boolean,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onSearchClose: () -> Unit,
    menuDropdown: @Composable () -> Unit,
    filterDropdown: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    filterIcon: ImageVector? = null,
    /** Tapping the "MuCephei" title opens the About dialog. */
    onTitleClick: (() -> Unit)? = null,
    /** Shown next to search while a P2P session is active. */
    showLiveCanvas: Boolean = false,
    onLiveCanvasClick: () -> Unit = {},
    /** Packages of the apps notes were shared from; only apps that still have notes are passed in. */
    sourceApps: List<String> = emptyList(),
    selectedSource: String? = null,
    onSourceClick: (String) -> Unit = {}
) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(searchActive) {
        if (searchActive) {
            try { focusRequester.requestFocus() } catch (_: Exception) { }
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box {
                IconButton(onClick = onMenuClick) {
                    Icon(
                        imageVector = Icons.Rounded.Menu,
                        contentDescription = "Menu",
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
                menuDropdown()
            }
            if (!searchActive) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // Only while two phones are paired: opens the shared drawing canvas.
                    if (showLiveCanvas) {
                        IconButton(onClick = onLiveCanvasClick) {
                            Icon(
                                imageVector = androidx.compose.material.icons.Icons.Rounded.Brush,
                                contentDescription = "Live canvas",
                                tint = Color(0xFF2A9D8F)
                            )
                        }
                    }
                    IconButton(onClick = onSearchClick) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = "Search",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }

        if (searchActive) {
            Spacer(modifier = Modifier.height(4.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .glassPill(cornerRadius = 28.dp, emphasis = 0.6f)
                    .clip(RoundedCornerShape(28.dp))
            ) {
                TextField(
                    value = searchQuery,
                    onValueChange = onSearchQueryChange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester),
                    singleLine = true,
                    placeholder = {
                        Text(
                            text = "Search notes",
                            style = HandwritingTypography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                        )
                    },
                    trailingIcon = {
                        IconButton(onClick = onSearchClose) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Close search",
                                tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                            )
                        }
                    },
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        disabledContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                        disabledIndicatorColor = Color.Transparent
                    )
                )
            }
        } else {
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "MuCephei\nNotes",
                style = GlassDisplayTitle,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = if (onTitleClick != null) {
                    Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = onTitleClick)
                } else Modifier
            )
            Spacer(modifier = Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
            Box {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onFilterClick)
                        .padding(vertical = 4.dp)
                ) {
                    if (filterIcon != null) {
                        Icon(
                            imageVector = filterIcon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.size(8.dp))
                    }
                    Text(
                        text = filterLabel,
                        style = HandwritingTypography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.size(6.dp))
                    Icon(
                        imageVector = Icons.Rounded.ExpandMore,
                        contentDescription = "Change filter",
                        tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                        modifier = Modifier.size(20.dp)
                    )
                }
                filterDropdown()
            }
            if (sourceApps.isNotEmpty()) {
                // Pinned to the right edge; scrolls sideways if there are more apps than fit.
                Box(modifier = Modifier.weight(1f).padding(start = 12.dp), contentAlignment = Alignment.CenterEnd) {
                    val chipScroll = androidx.compose.foundation.rememberScrollState()
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.horizontalScroll(chipScroll, reverseScrolling = true)
                    ) {
                        sourceApps.forEach { pkg ->
                            SourceAppChip(pkg = pkg, selected = pkg == selectedSource, onClick = { onSourceClick(pkg) })
                        }
                    }
                }
            }
            }
        }
    }
}

@Composable
private fun CaptureChoice(label: String, icon: ImageVector, tint: Color, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .height(44.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp)
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
        Spacer(modifier = Modifier.width(7.dp))
        Text(
            text = label,
            style = HandwritingTypography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

/**
 * Bottom-right: the main glowing "new note" feather. Tap it and a new note opens at once. Press and hold it and
 * the quick actions (Brainstorm, voice note, camera) unfold above it:
 *
 *  - keep the finger down and slide up to one, then lift to pick it (like locking a voice message), or
 *  - lift without sliding and the actions stay open for a few seconds, so you can simply tap one.
 *
 * Closed, nothing sits above the feather, so it never covers the buttons on a note card. The voice-note button
 * is the one exception: while a recording runs, its stop button stays on screen.
 */
@Composable
fun CapsuleFabCluster(
    isRecording: Boolean,
    onMic: () -> Unit,
    onCamera: () -> Unit,
    onCreate: () -> Unit,
    modifier: Modifier = Modifier,
    /** While true a glass Photo / Video pill unfolds to the left of the camera button. */
    captureMenuOpen: Boolean = false,
    onCapturePhoto: () -> Unit = {},
    onCaptureVideo: () -> Unit = {},
    /** Starts a brainstorming session from the user's interest tags. Null hides the button. */
    onBrainstorm: (() -> Unit)? = null
) {
    val spec = LocalGlassTheme.current
    val primary = if (spec.enabled) spec.glowColor else MaterialTheme.colorScheme.primary
    val coral = Color(0xFFE76F51)
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val hitSlopPx = with(LocalDensity.current) { 12.dp.toPx() }

    var menuOpen by remember { mutableStateOf(false) }
    var holding by remember { mutableStateOf(false) }
    var pressed by remember { mutableStateOf(false) }
    var hovered by remember { mutableStateOf(-1) } // 0 Brainstorm, 1 voice note, 2 camera, -1 none
    var hintVisible by remember { mutableStateOf(false) }
    var fabCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val bounds = remember { arrayOfNulls<Rect>(3) }
    val menuVisible = menuOpen || captureMenuOpen

    val latestCreate by rememberUpdatedState(onCreate)
    val latestMic by rememberUpdatedState(onMic)
    val latestCamera by rememberUpdatedState(onCamera)
    val latestBrainstorm by rememberUpdatedState(onBrainstorm)
    val latestMenuOpen by rememberUpdatedState(menuOpen)

    fun runAction(index: Int) {
        when (index) {
            0 -> latestBrainstorm?.invoke()
            1 -> latestMic()
            2 -> latestCamera()
        }
    }

    // Opened by a hold and then left alone: fold away after a few seconds (not while a finger is down).
    LaunchedEffect(menuOpen, holding, captureMenuOpen) {
        if (menuOpen && !holding && !captureMenuOpen) {
            delay(6_000)
            menuOpen = false
        }
    }
    LaunchedEffect(menuVisible) {
        if (!menuVisible) for (i in bounds.indices) bounds[i] = null
    }
    BackHandler(enabled = menuOpen) { menuOpen = false }

    // A one-time hint, so the hold gesture can be found: shown a moment after the first visit, then never again.
    LaunchedEffect(Unit) {
        val prefs = context.getSharedPreferences("capsule_prefs", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("fab_hint_seen", false)) {
            delay(800)
            if (!latestMenuOpen) hintVisible = true
            delay(4_500)
            hintVisible = false
            prefs.edit().putBoolean("fab_hint_seen", true).apply()
        }
    }
    LaunchedEffect(menuOpen) {
        if (menuOpen) {
            hintVisible = false
            context.getSharedPreferences("capsule_prefs", Context.MODE_PRIVATE).edit().putBoolean("fab_hint_seen", true).apply()
        }
    }

    Column(
        modifier = modifier.padding(end = 18.dp, bottom = 18.dp),
        horizontalAlignment = Alignment.End
    ) {
        // The three quick actions: only while open.
        AnimatedVisibility(
            visible = menuVisible,
            enter = fadeIn() + scaleIn(initialScale = 0.6f, transformOrigin = TransformOrigin(1f, 1f)) + expandVertically(expandFrom = Alignment.Bottom),
            exit = fadeOut() + scaleOut(targetScale = 0.6f, transformOrigin = TransformOrigin(1f, 1f)) + shrinkVertically(shrinkTowards = Alignment.Bottom)
        ) {
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.padding(bottom = 14.dp)
            ) {
                if (onBrainstorm != null) {
                    QuickAction(
                        index = 0,
                        label = "Brainstorm",
                        hovered = hovered == 0,
                        showLabel = true,
                        primary = primary,
                        bounds = bounds
                    ) {
                        GlassIconButton(
                            onClick = { menuOpen = false; onBrainstorm() },
                            icon = Icons.Rounded.Lightbulb,
                            contentDescription = "Brainstorm",
                            tint = primary
                        )
                    }
                }
                QuickAction(
                    index = 1,
                    label = if (isRecording) "Stop recording" else "Voice note",
                    hovered = hovered == 1,
                    showLabel = true,
                    primary = primary,
                    bounds = bounds
                ) {
                    GlassIconButton(
                        onClick = { menuOpen = false; onMic() },
                        icon = if (isRecording) Icons.Rounded.Stop else Icons.Rounded.Mic,
                        contentDescription = if (isRecording) "Stop Recording" else "Quick Voice Note",
                        tint = if (isRecording) Color.White else coral,
                        glowTint = coral,
                        solidContainer = if (isRecording) coral else null
                    )
                }
                QuickAction(
                    index = 2,
                    label = "Camera",
                    hovered = hovered == 2,
                    showLabel = !captureMenuOpen,
                    primary = primary,
                    bounds = bounds,
                    leading = {
                        AnimatedVisibility(
                            visible = captureMenuOpen,
                            enter = fadeIn() + scaleIn(initialScale = 0.7f, transformOrigin = TransformOrigin(1f, 0.5f)),
                            exit = fadeOut() + scaleOut(targetScale = 0.7f, transformOrigin = TransformOrigin(1f, 0.5f))
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .padding(end = 10.dp)
                                    .height(44.dp)
                                    .glassPill(cornerRadius = 22.dp, emphasis = 0.9f, tint = primary)
                                    .clip(RoundedCornerShape(22.dp))
                            ) {
                                CaptureChoice(label = "Photo", icon = Icons.Rounded.PhotoCamera, tint = primary, onClick = onCapturePhoto)
                                Box(
                                    modifier = Modifier
                                        .width(1.dp)
                                        .height(22.dp)
                                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.18f))
                                )
                                CaptureChoice(label = "Video", icon = Icons.Rounded.Videocam, tint = coral, onClick = onCaptureVideo)
                            }
                        }
                    }
                ) {
                    GlassIconButton(
                        onClick = { menuOpen = false; onCamera() },
                        icon = if (captureMenuOpen) Icons.Rounded.Close else Icons.Rounded.CameraAlt,
                        contentDescription = if (captureMenuOpen) "Close capture options" else "Camera Capture",
                        tint = primary
                    )
                }
            }
        }

        // A running recording must always be stoppable, even with the actions folded away.
        if (isRecording && !menuVisible) {
            GlassIconButton(
                onClick = onMic,
                icon = Icons.Rounded.Stop,
                contentDescription = "Stop Recording",
                tint = Color.White,
                glowTint = coral,
                solidContainer = coral,
                modifier = Modifier.padding(bottom = 14.dp)
            )
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            AnimatedVisibility(
                visible = hintVisible,
                enter = fadeIn() + scaleIn(initialScale = 0.8f, transformOrigin = TransformOrigin(1f, 0.5f)),
                exit = fadeOut() + scaleOut(targetScale = 0.8f, transformOrigin = TransformOrigin(1f, 0.5f))
            ) {
                Text(
                    text = "Hold for more",
                    style = HandwritingTypography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .padding(end = 10.dp)
                        .height(32.dp)
                        .glassPill(cornerRadius = 16.dp, emphasis = 0.7f, tint = primary)
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }

            val pressScale by animateFloatAsState(if (pressed) 0.92f else 1f, label = "fabPress")
            Box(
                modifier = Modifier
                    .size(60.dp)
                    .graphicsLayer { scaleX = pressScale; scaleY = pressScale }
                    .then(if (spec.enabled) Modifier.glowingFabAura(primary, intensity = spec.glowIntensity + 0.2f) else Modifier)
                    .onGloballyPositioned { fabCoords = it }
                    .pointerInput(Unit) {
                        val longPressMs = viewConfiguration.longPressTimeoutMillis
                        val slop = viewConfiguration.touchSlop
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            pressed = true
                            // 1 = lifted (a tap), 2 = slid away before the hold finished
                            var outcome = 0
                            val timedOut = withTimeoutOrNull(longPressMs) {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == down.id }
                                    if (change == null) { outcome = 2; break }
                                    if (!change.pressed) { outcome = 1; break }
                                    if ((change.position - down.position).getDistance() > slop) { outcome = 2; break }
                                }
                            } == null
                            if (!timedOut) {
                                pressed = false
                                // A tap: new note right away (or, if the actions are open, just fold them away).
                                if (outcome == 1) {
                                    if (latestMenuOpen) menuOpen = false else latestCreate()
                                }
                                return@awaitEachGesture
                            }

                            // Held: unfold the actions and follow the finger without lifting it.
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            holding = true
                            menuOpen = true
                            hovered = -1
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                val coords = fabCoords
                                val root = if (coords != null && coords.isAttached) coords.localToRoot(change.position) else null
                                val over = if (root == null) -1 else bounds.indexOfFirst { it != null && it.inflate(hitSlopPx).contains(root) }
                                if (over != hovered) {
                                    hovered = over
                                    if (over >= 0) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                                change.consume()
                                if (!change.pressed) {
                                    // Lifted on an action: do it. Lifted anywhere else: leave the actions open to tap.
                                    if (over >= 0) {
                                        menuOpen = false
                                        runAction(over)
                                    }
                                    break
                                }
                            }
                            hovered = -1
                            holding = false
                            pressed = false
                        }
                    }
                    .semantics(mergeDescendants = true) {
                        contentDescription = "New note"
                        role = Role.Button
                        onClick(label = "New note") { latestCreate(); true }
                        onLongClick(label = "Show quick actions") { menuOpen = true; true }
                    }
            ) {
                Surface(
                    shape = CircleShape,
                    color = if (spec.enabled) primary.copy(alpha = 0.32f) else primary,
                    contentColor = if (spec.enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onPrimary,
                    shadowElevation = if (spec.enabled) 0.dp else 6.dp,
                    modifier = Modifier
                        .size(60.dp)
                        .then(
                            if (spec.enabled) {
                                Modifier.glowingBorder(
                                    cornerRadius = 30.dp,
                                    glowColor = primary,
                                    glowSecondaryColor = spec.glowSecondaryColor,
                                    intensity = 0.8f,
                                    glowRadius = 6.dp,
                                    strokeWidth = 1.dp
                                )
                            } else Modifier
                        )
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                        Icon(
                            imageVector = AppIcons.Feather,
                            contentDescription = null,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }
            }
        }
    }
}

/** One quick action: a small name label, optional extra content, and the round button (which grows when the finger is over it). */
@Composable
internal fun QuickAction(
    index: Int,
    label: String,
    hovered: Boolean,
    showLabel: Boolean,
    primary: Color,
    bounds: Array<Rect?>,
    leading: @Composable () -> Unit = {},
    /** Puts a mostly opaque backing under the label, for use over busy content such as a web page. */
    solidLabel: Boolean = false,
    button: @Composable () -> Unit
) {
    val scale by animateFloatAsState(if (hovered) 1.2f else 1f, label = "quickActionHover")
    Row(verticalAlignment = Alignment.CenterVertically) {
        leading()
        if (showLabel) {
            Text(
                text = label,
                style = HandwritingTypography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .padding(end = 10.dp)
                    .height(30.dp)
                    .then(if (solidLabel) Modifier.floatingBacking(15.dp) else Modifier)
                    .glassPill(cornerRadius = 15.dp, emphasis = if (hovered) 1f else 0.6f, tint = if (hovered) primary else null)
                    .padding(horizontal = 12.dp, vertical = 5.dp)
            )
        }
        Box(
            modifier = Modifier
                .graphicsLayer { scaleX = scale; scaleY = scale }
                .onGloballyPositioned { bounds[index] = it.boundsInRoot() }
        ) {
            button()
        }
    }
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun GlassIconButtonPreview() {
    GlassIconButton(
        onClick = {},
        icon = AppIcons.Feather,
        contentDescription = "New"
    )
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun CapsuleHeaderPreview() {
    CapsuleHeader(
        filterLabel = "All Notes",
        onFilterClick = {},
        onMenuClick = {},
        onSearchClick = {},
        searchActive = false,
        searchQuery = "",
        onSearchQueryChange = {},
        onSearchClose = {},
        menuDropdown = {},
        filterDropdown = {}
    )
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun CapsuleFabClusterPreview() {
    CapsuleFabCluster(
        isRecording = false,
        onMic = {},
        onCamera = {},
        onCreate = {}
    )
}


@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun CaptureChoicePreview() {
    CaptureChoice(
        label = "Preview",
        icon = androidx.compose.material.icons.Icons.Default.Add,
        tint = androidx.compose.ui.graphics.Color(0xFFE8A25C),
        onClick = {}
    )
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun QuickActionPreview() {
    QuickAction(
        index = 1,
        label = "Preview",
        hovered = false,
        showLabel = true,
        primary = androidx.compose.ui.graphics.Color(0xFFE8A25C),
        bounds = arrayOfNulls<androidx.compose.ui.geometry.Rect>(3),
        button = {}
    )
}

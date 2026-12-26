package com.mucephei.app.ui.screens.oasis

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.draw.clip
import com.mucephei.app.theme.glassPill
import com.mucephei.app.theme.glassCard
import com.mucephei.app.theme.LocalGlassTheme
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.StickyNote2
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mucephei.app.theme.HandwritingTypography
import com.mucephei.app.ui.intro.swipeTutorialAnchor
import kotlinx.coroutines.launch

@Composable
fun OasisBottomBar(
    addressInputState: TextFieldValue,
    onAddressValueChange: (TextFieldValue) -> Unit,
    historyList: List<HistoryItem> = emptyList(),
    canGoBack: Boolean,
    canGoForward: Boolean,
    tabsCount: Int,
    pagerState: PagerState,
    onBackClick: () -> Unit,
    onForwardClick: () -> Unit,
    onNavigate: (String) -> Unit,
    onTabsClick: () -> Unit,
    onSpeedDialHomeClick: () -> Unit,
    onAddSpeedDialClick: () -> Unit = {},
    onBookmarkPageClick: () -> Unit,
    onBookmarksClick: () -> Unit,
    onHistoryClick: () -> Unit,
    onDownloadManagerClick: () -> Unit,
    onBrowserSettingsClick: () -> Unit,
    onNewTab: () -> Unit,
    modifier: Modifier = Modifier,
    onAskAiClick: () -> Unit = {},
    /** Reports whether the address field currently has focus (lets the host drop focus on outside touches). */
    onAddressFocusChange: (Boolean) -> Unit = {},
    /** True when a web page (not the Speed Dial) is open: page actions are offered only then. */
    pageLoaded: Boolean = false,
    desktopSite: Boolean = false,
    canReopenTab: Boolean = false,
    onFindInPage: () -> Unit = {},
    onToggleDesktop: () -> Unit = {},
    onSharePage: () -> Unit = {},
    onCopyLink: () -> Unit = {},
    onOpenExternal: () -> Unit = {},
    onPrintPage: () -> Unit = {},
    onReopenTab: () -> Unit = {},
    onReloadClick: () -> Unit = {},
    isLoading: Boolean = false,
    /** The floating Ask AI button is on, so the menu does not need its own "Ask AI" while a page is open. */
    askAiButtonShown: Boolean = false,
    /** The floating page-actions button is on: Reload, Find in page, Back and Share are there, not in this menu. */
    pageActionsButtonShown: Boolean = false,
    /** Address of the page on screen; blank on the Speed Dial. */
    pageUrl: String = ""
) {
    val scope = rememberCoroutineScope()
    val glass = LocalGlassTheme.current
    val swipeContext = androidx.compose.ui.platform.LocalContext.current
    val swipePrefs = remember {
        swipeContext.getSharedPreferences("app_swipe_settings", android.content.Context.MODE_PRIVATE)
    }
    var showMenu by remember { mutableStateOf(false) }
    var showPageTools by remember { mutableStateOf(false) }
    LaunchedEffect(showMenu) { if (!showMenu) showPageTools = false }
    var isFocused by remember { mutableStateOf(false) }
    // The address bar can only take focus after the user has physically touched it. Without this,
    // Compose hands focus to it on its own (opening a Speed Dial, tab changes, returning to the page...).
    var userTouchedAddressBar by remember { mutableStateOf(false) }

    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    // True once the field has switched from the domain to the full, selected address.
    var isEditing by remember { mutableStateOf(false) }
    val latestInput by rememberUpdatedState(addressInputState)
    val latestPageUrl by rememberUpdatedState(pageUrl)
    LaunchedEffect(isFocused) {
        if (isFocused) {
            // Wait a frame so the tap that gave focus cannot replace the selection with a cursor.
            withFrameNanos { }
            val text = latestPageUrl.ifBlank { latestInput.text }
            onAddressValueChange(TextFieldValue(text = text, selection = TextRange(0, text.length)))
            isEditing = true
        } else {
            isEditing = false
        }
    }
    fun collapseAddressBar() {
        focusManager.clearFocus(force = true)
        keyboardController?.hide()
    }
    // System back first collapses the address bar, instead of leaving the screen.
    BackHandler(enabled = isFocused) { collapseAddressBar() }
    DisposableEffect(Unit) { onDispose { onAddressFocusChange(false) } }

    val query = addressInputState.text.trim()
    val autocompleteSuggestions = remember(query, historyList) {
        if (query.isEmpty()) {
            emptyList()
        } else {
            historyList
                .distinctBy { it.url }
                .filter { item ->
                    item.url.contains(query, ignoreCase = true) ||
                    item.title.contains(query, ignoreCase = true)
                }
                .take(5)
        }
    }

    OasisBarContainer(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (isFocused && autocompleteSuggestions.isNotEmpty()) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (glass.enabled) Modifier.glassCard(cornerRadius = 18.dp, emphasis = 0.4f) else Modifier),
                    shape = RoundedCornerShape(if (glass.enabled) 18.dp else 16.dp),
                    color = if (glass.enabled) Color.Transparent else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.95f),
                    tonalElevation = if (glass.enabled) 0.dp else 4.dp,
                    border = if (glass.enabled) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                    ) {
                        autocompleteSuggestions.forEach { item ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        collapseAddressBar()
                                        onAddressValueChange(TextFieldValue(text = item.url, selection = TextRange(item.url.length)))
                                        onNavigate(item.url)
                                    }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.History,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Column(
                                    modifier = Modifier.weight(1f)
                                ) {
                                    if (item.title.isNotBlank()) {
                                        Text(
                                            text = item.title,
                                            style = HandwritingTypography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Text(
                                        text = item.url,
                                        style = HandwritingTypography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        onAddressValueChange(TextFieldValue(text = item.url, selection = TextRange(item.url.length)))
                                    },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.NorthWest,
                                        contentDescription = "Fill Address",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min)
                    // Page-swipe is disabled while the address field is focused, so horizontal drags
                    // move the cursor / selection handles instead of switching pages.
                    .pointerInput(isFocused) {
                        if (isFocused) return@pointerInput
                        detectHorizontalDragGestures(
                            onHorizontalDrag = { change, dragAmount ->
                                if (!pagerState.isScrollInProgress) {
                                    change.consume()
                                    scope.launch {
                                        val threshold = swipePrefs.getFloat("oasis_sensitivity", 5f)
                                        val targetPage = if (dragAmount < -threshold) {
                                            0
                                        } else if (dragAmount > threshold) {
                                            1
                                        } else {
                                            pagerState.currentPage
                                        }
                                        if (targetPage != pagerState.currentPage) {
                                            pagerState.animateScrollToPage(targetPage)
                                        }
                                    }
                                }
                            }
                        )
                    },
                verticalAlignment = Alignment.CenterVertically
            ) {
                /* Back Button
                OasisActionButton(
                    onClick = onBackClick,
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back",
                    tint = if (canGoBack) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f),
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.8f),
                    modifier = Modifier
                        .fillMaxHeight()
                        .aspectRatio(1f)
                ) */

                /* Forward Button
                OasisActionButton(
                    onClick = onForwardClick,
                    icon = Icons.AutoMirrored.Rounded.ArrowForward,
                    contentDescription = "Forward",
                    tint = if (canGoForward) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f),
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.8f),
                    modifier = Modifier
                        .fillMaxHeight()
                        .aspectRatio(1f)
                )*/

                // Address Input Field
                val isUrl = isUrlInput(addressInputState.text)
                val restingValue = TextFieldValue(
                    if (pageUrl.isBlank()) addressInputState.text else displayAddress(pageUrl)
                )
                OutlinedTextField(
                    value = if (isEditing) addressInputState else restingValue,
                    // While resting the field shows only the domain, which must never overwrite the address.
                    onValueChange = { if (isEditing) onAddressValueChange(it) },
                    modifier = Modifier
                        .weight(1f)
                        .pointerInput(Unit) {
                            awaitPointerEventScope {
                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                    if (event.changes.any { it.pressed }) userTouchedAddressBar = true
                                }
                            }
                        }
                        .focusProperties { canFocus = userTouchedAddressBar }
                        .onFocusChanged { focusState ->
                            isFocused = focusState.isFocused
                            onAddressFocusChange(focusState.isFocused)
                            if (!focusState.isFocused) userTouchedAddressBar = false
                        },
                    shape = RoundedCornerShape(24.dp),
                    colors = if (glass.enabled) {
                        androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = Color.White.copy(alpha = 0.10f),
                            unfocusedContainerColor = Color.White.copy(alpha = 0.06f),
                            focusedBorderColor = glass.glowColor.copy(alpha = 0.85f),
                            unfocusedBorderColor = Color.White.copy(alpha = 0.22f)
                        )
                    } else {
                        androidx.compose.material3.OutlinedTextFieldDefaults.colors()
                    },
                    textStyle = HandwritingTypography.bodySmall,
                    // singleLine, not maxLines = 1: the latter wraps at "://" and leaves only "http" visible.
                    singleLine = true,
                    placeholder = { Text("Search or URL") },
                    keyboardOptions = KeyboardOptions(
                        imeAction = if (isUrl) ImeAction.Go else ImeAction.Search
                    ),
                    keyboardActions = KeyboardActions(
                        onGo = {
                            collapseAddressBar()
                            onNavigate(addressInputState.text)
                        },
                        onSearch = {
                            collapseAddressBar()
                            onNavigate(addressInputState.text)
                        },
                        onDone = {
                            collapseAddressBar()
                            onNavigate(addressInputState.text)
                        }
                    ),
                    // Editing: collapse button. Resting: a lock for HTTPS pages.
                    leadingIcon = if (isFocused) {
                        {
                            IconButton(onClick = { collapseAddressBar() }) {
                                Icon(
                                    imageVector = Icons.Rounded.KeyboardArrowDown,
                                    contentDescription = "Close address bar",
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    } else if (pageUrl.startsWith("https://", ignoreCase = true)) {
                        {
                            Icon(
                                imageVector = Icons.Rounded.Lock,
                                contentDescription = "Secure connection",
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    } else null,
                    // Clear and Go only while editing, so the resting pill is all domain.
                    trailingIcon = if (isFocused) {
                        {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (addressInputState.text.isNotEmpty()) {
                                    IconButton(onClick = { onAddressValueChange(TextFieldValue("")) }) {
                                        Icon(Icons.Rounded.Close, contentDescription = "Clear Address", modifier = Modifier.size(18.dp))
                                    }
                                }
                                IconButton(onClick = {
                                    val target = addressInputState.text
                                    collapseAddressBar()
                                    onNavigate(target)
                                }) {
                                    Icon(
                                        imageVector = if (isUrl) Icons.AutoMirrored.Rounded.ArrowForward else Icons.Rounded.Search,
                                        contentDescription = if (isUrl) "Go" else "Search"
                                    )
                                }
                            }
                        }
                    } else null
                )

                // Action buttons: hidden while the address field is focused so it can use the full row width.
                AnimatedVisibility(
                    visible = !isFocused,
                    enter = fadeIn() + expandHorizontally(expandFrom = Alignment.Start),
                    exit = fadeOut() + shrinkHorizontally(shrinkTowards = Alignment.Start)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxHeight()
                            .padding(start = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Menu / More Options Dropdown
                        Box(modifier = Modifier.fillMaxHeight()) {
                            OasisActionButton(
                                onClick = { showMenu = true },
                                icon = Icons.Rounded.MoreVert,
                                contentDescription = "Menu",
                                tint = MaterialTheme.colorScheme.primary,
                                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.8f),
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .aspectRatio(1f)
                            )
                            DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                                // Closes the menu, then runs the action.
                                fun go(action: () -> Unit): () -> Unit = { showMenu = false; action() }

                                // The floating Ask AI pill covers this while a page is open.
                                if (!askAiButtonShown || !pageLoaded) {
                                    OasisMenuItem("Ask AI", com.mucephei.app.ui.components.AppIcons.Sparkles, onClick = go(onAskAiClick))
                                }
                                if (pageLoaded) {
                                    // These four live on the floating page-actions button; the menu only has them when it is off.
                                    if (!pageActionsButtonShown) {
                                        OasisMenuItem(if (isLoading) "Stop loading" else "Reload", if (isLoading) Icons.Rounded.Close else Icons.Rounded.Refresh, onClick = go(onReloadClick))
                                        OasisMenuItem("Find in page", Icons.Rounded.Search, onClick = go(onFindInPage))
                                        OasisMenuItem("Back", Icons.AutoMirrored.Rounded.ArrowBack, enabled = canGoBack, onClick = go(onBackClick))
                                        OasisMenuItem("Share page", Icons.Rounded.Share, onClick = go(onSharePage))
                                    }
                                    // Forward only appears when there is somewhere to go forward to.
                                    if (canGoForward) {
                                        OasisMenuItem("Forward", Icons.AutoMirrored.Rounded.ArrowForward, onClick = go(onForwardClick))
                                    }
                                    OasisMenuItem(if (desktopSite) "Mobile site" else "Desktop site", Icons.Rounded.DesktopWindows, onClick = go(onToggleDesktop))
                                    OasisMenuItem("Bookmark page", Icons.Rounded.Bookmark, onClick = go(onBookmarkPageClick))
                                    // The rarely used page tools share one folded entry.
                                    OasisMenuItem(
                                        "More page options",
                                        Icons.Rounded.MoreHoriz,
                                        trailing = if (showPageTools) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                        onClick = { showPageTools = !showPageTools }
                                    )
                                    if (showPageTools) {
                                        OasisMenuItem("Copy link", Icons.Rounded.ContentCopy, indent = true, onClick = go(onCopyLink))
                                        OasisMenuItem("Open in another app", Icons.Rounded.OpenInNew, indent = true, onClick = go(onOpenExternal))
                                        OasisMenuItem("Print / save as PDF", Icons.Rounded.Print, indent = true, onClick = go(onPrintPage))
                                        OasisMenuItem("Add to Speed Dial", Icons.Rounded.AddCircleOutline, indent = true, onClick = go(onAddSpeedDialClick))
                                    }
                                } else {
                                    OasisMenuItem("Add to Speed Dial", Icons.Rounded.AddCircleOutline, onClick = go(onAddSpeedDialClick))
                                }
                                OasisMenuItem("Notes", Icons.Rounded.StickyNote2, onClick = go(onNewTab))
                                OasisMenuItem("Haven chat", com.mucephei.app.ui.components.AppIcons.Sparkles, onClick = go(onTabsClick))
                                if (canReopenTab) {
                                    OasisMenuItem("Reopen closed tab", Icons.Rounded.Restore, onClick = go(onReopenTab))
                                }
                                OasisMenuItem("Bookmarks", Icons.Rounded.Bookmarks, onClick = go(onBookmarksClick))
                                OasisMenuItem("History", Icons.Rounded.History, onClick = go(onHistoryClick))
                                OasisMenuItem("Downloads", Icons.Rounded.Download, onClick = go(onDownloadManagerClick))
                                OasisMenuItem("Settings", Icons.Rounded.Settings, onClick = go(onBrowserSettingsClick))
                                OasisMenuItem("Home", Icons.Rounded.Language, onClick = go(onSpeedDialHomeClick))
                            }
                        }
                    }
                }
            }
        }
    }
}

/** What the resting address bar shows: the host of a web page, otherwise the address itself. */
private fun displayAddress(url: String): String {
    if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) return url
    return android.net.Uri.parse(url).host?.removePrefix("www.")?.takeIf { it.isNotBlank() } ?: url
}

@Composable
private fun OasisBarContainer(modifier: Modifier, content: @Composable () -> Unit) {
    val glass = LocalGlassTheme.current
    if (glass.enabled) {
        // Floating glass pane instead of a full-width slab, so the page shows around it.
        Box(
            modifier = modifier
                .padding(horizontal = 10.dp, vertical = 6.dp)
                // Reports this pane's position to the swipe tutorial, which blurs it while the tip is showing.
                .swipeTutorialAnchor(30.dp)
                .glassCard(cornerRadius = 30.dp, emphasis = 0.7f)
                .clip(RoundedCornerShape(30.dp))
        ) { content() }
    } else {
        Surface(
            modifier = modifier.swipeTutorialAnchor(24.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
            tonalElevation = 6.dp,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
        ) { content() }
    }
}

@Composable
private fun OasisActionButton(
    onClick: () -> Unit,
    icon: ImageVector,
    contentDescription: String,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.primary,
    containerColor: Color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.8f)
) {
    val glass = LocalGlassTheme.current
    if (glass.enabled) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = modifier
                .glassPill(cornerRadius = 40.dp, emphasis = 0.45f, tint = glass.glowColor)
                .clip(CircleShape)
                .clickable(onClick = onClick)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = glass.glowColor,
                modifier = Modifier.size(20.dp)
            )
        }
    } else {
        Surface(
            onClick = onClick,
            shape = CircleShape,
            color = containerColor,
            modifier = modifier
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.fillMaxSize()
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = contentDescription,
                    tint = tint,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun OasisBottomBarPreview() {
    val pagerState = androidx.compose.foundation.pager.rememberPagerState(pageCount = { 3 })
    OasisBottomBar(
        addressInputState = androidx.compose.ui.text.input.TextFieldValue("https://example.com"),
        onAddressValueChange = {},
        canGoBack = false,
        canGoForward = false,
        tabsCount = 1,
        pagerState = pagerState,
        onBackClick = {},
        onForwardClick = {},
        onNavigate = {},
        onTabsClick = {},
        onSpeedDialHomeClick = {},
        onBookmarkPageClick = {},
        onBookmarksClick = {},
        onHistoryClick = {},
        onDownloadManagerClick = {},
        onBrowserSettingsClick = {},
        onNewTab = {}
    )
}



/** One row of the Oasis menu. [indent] marks an entry inside a folded group; [trailing] is its expand arrow. */
@Composable
private fun OasisMenuItem(
    text: String,
    icon: ImageVector,
    onClick: () -> Unit,
    enabled: Boolean = true,
    indent: Boolean = false,
    trailing: ImageVector? = null
) {
    DropdownMenuItem(
        text = { Text(text) },
        enabled = enabled,
        onClick = onClick,
        leadingIcon = { Icon(icon, contentDescription = null) },
        trailingIcon = trailing?.let { { Icon(it, contentDescription = null) } },
        modifier = if (indent) Modifier.padding(start = 14.dp) else Modifier
    )
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun OasisBarContainerPreview() {
    OasisBarContainer(
        modifier = androidx.compose.ui.Modifier,
        content = {}
    )
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun OasisActionButtonPreview() {
    OasisActionButton(
        onClick = {},
        icon = androidx.compose.material.icons.Icons.Default.Add,
        contentDescription = "Preview"
    )
}

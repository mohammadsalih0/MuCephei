package com.mucephei.app.ui.screens.oasis

import com.mucephei.app.theme.glassCard
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Tab
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.shape.CircleShape
import com.mucephei.app.ui.components.glassAccent2
import com.mucephei.app.ui.components.GlassTextField
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Checkbox
import com.mucephei.app.ui.components.glassAccent
import com.mucephei.app.ui.components.GlassSegmented
import com.mucephei.app.ui.components.GlassSwitchRow
import com.mucephei.app.ui.components.GlassButton
import com.mucephei.app.ui.components.GlassSection
import com.mucephei.app.ui.components.GlassDialog
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mucephei.app.theme.HandwritingTypography

/** One row in a glass list (history, bookmarks, tabs): coloured initial, title, address, optional trailing action. */
@Composable
private fun OasisLinkRow(
    title: String,
    url: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    trailing: (@Composable () -> Unit)? = null
) {
    val accent = glassAccent()
    val shape = RoundedCornerShape(18.dp)
    val host = url.removePrefix("https://").removePrefix("http://").removePrefix("www.").substringBefore('/')
    val initial = (title.ifBlank { host }).firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "\u2022"
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (selected) accent.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.07f))
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) accent else Color.White.copy(alpha = 0.14f),
                shape = shape
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(38.dp)
                .background(accent.copy(alpha = 0.20f), CircleShape)
                .border(1.dp, accent.copy(alpha = 0.40f), CircleShape)
        ) {
            Text(initial, style = HandwritingTypography.titleSmall, color = accent)
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title.ifBlank { host.ifBlank { "Untitled" } },
                style = HandwritingTypography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = host.ifBlank { url },
                style = HandwritingTypography.labelMedium,
                color = accent.copy(alpha = 0.9f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (trailing != null) {
            Spacer(modifier = Modifier.width(6.dp))
            trailing()
        }
    }
}

@Composable
private fun OasisEmptyState(icon: androidx.compose.ui.graphics.vector.ImageVector, message: String) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 28.dp)
    ) {
        Icon(icon, contentDescription = null, tint = glassAccent().copy(alpha = 0.7f), modifier = Modifier.size(40.dp))
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            message,
            style = HandwritingTypography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
        )
    }
}

@Composable
fun AiActionsDialog(
    selectedText: String,
    onDismiss: () -> Unit,
    onSaveAsNote: () -> Unit,
    onSendToHaven: () -> Unit,
    onSummarize: () -> Unit,
    onDefine: () -> Unit,
    onExplain: () -> Unit
) {
    val accent2 = glassAccent2()
    GlassDialog(
        anchorBottom = true,
        title = "Text & AI actions",
        icon = Icons.Rounded.AutoAwesome,
        onDismiss = onDismiss,
        footer = {
            GlassButton(text = "Close", onClick = onDismiss, modifier = Modifier.weight(1f), filled = true)
        }
    ) {
        GlassSection(title = "Selected text", icon = Icons.Rounded.Bookmark) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 160.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.White.copy(alpha = 0.06f))
                    .padding(12.dp)
            ) {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        text = selectedText,
                        style = HandwritingTypography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.88f)
                    )
                }
            }
        }
        GlassSection(title = "Keep it", icon = Icons.Rounded.Bookmark) {
            GlassButton(
                text = "Save as note to Capsule",
                icon = Icons.Rounded.Bookmark,
                filled = true,
                modifier = Modifier.fillMaxWidth(),
                onClick = onSaveAsNote
            )
        }
        GlassSection(title = "Ask Haven", icon = Icons.Rounded.AutoAwesome) {
            GlassButton(
                text = "Send to AI Haven",
                icon = Icons.Rounded.AutoAwesome,
                tint = accent2,
                modifier = Modifier.fillMaxWidth(),
                onClick = onSendToHaven
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                GlassButton(text = "Summarize", onClick = onSummarize, modifier = Modifier.weight(1f))
                GlassButton(text = "Define", onClick = onDefine, modifier = Modifier.weight(1f))
                GlassButton(text = "Explain", onClick = onExplain, modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
fun TabsSwitcherDialog(
    tabsList: List<BrowserTab>,
    activeTabId: String,
    onDismiss: () -> Unit,
    onNewTab: () -> Unit,
    onSelectTab: (BrowserTab) -> Unit,
    onCloseTab: (BrowserTab) -> Unit
) {
    GlassDialog(
        anchorBottom = true,
        title = "Open tabs",
        subtitle = "${tabsList.size} open",
        icon = Icons.Rounded.Tab,
        onDismiss = onDismiss,
        scrollable = false,
        footer = {
            GlassButton(text = "New tab", icon = Icons.Rounded.Add, onClick = onNewTab, modifier = Modifier.weight(1f), filled = true)
            GlassButton(text = "Close", onClick = onDismiss, modifier = Modifier.weight(1f))
        }
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(tabsList, key = { it.id }) { tab ->
                OasisLinkRow(
                    title = tab.title.ifBlank { "Speed Dial" },
                    url = tab.url.ifBlank { "Speed Dial Home" },
                    selected = tab.id == activeTabId,
                    onClick = { onSelectTab(tab) },
                    trailing = if (tabsList.size > 1) {
                        {
                            IconButton(onClick = { onCloseTab(tab) }, modifier = Modifier.size(36.dp)) {
                                Icon(Icons.Rounded.Close, contentDescription = "Close tab", tint = Color(0xFFFF8A80), modifier = Modifier.size(18.dp))
                            }
                        }
                    } else null
                )
            }
        }
    }
}

@Composable
fun ClearBrowsingDataDialog(
    onDismiss: () -> Unit,
    onConfirmClear: (clearHistory: Boolean, clearCookiesCache: Boolean, clearPasswords: Boolean, clearDownloads: Boolean) -> Unit
) {
    var clearHistory by remember { mutableStateOf(true) }
    var clearCookiesCache by remember { mutableStateOf(true) }
    var clearPasswords by remember { mutableStateOf(true) }
    var clearDownloads by remember { mutableStateOf(false) }
    GlassDialog(
        anchorBottom = true,
        title = "Clear browsing data",
        icon = Icons.Rounded.Delete,
        onDismiss = onDismiss,
        footer = {
            GlassButton(text = "Cancel", onClick = onDismiss, modifier = Modifier.weight(1f))
            GlassButton(
                text = "Clear data",
                icon = Icons.Rounded.Delete,
                filled = true,
                tint = Color(0xFFE5484D),
                modifier = Modifier.weight(1f),
                onClick = { onConfirmClear(clearHistory, clearCookiesCache, clearPasswords, clearDownloads) }
            )
        }
    ) {
        GlassSection(
            title = "What to clear",
            icon = Icons.Rounded.Delete,
            description = "This can't be undone."
        ) {
            GlassSwitchRow(title = "Browsing history", checked = clearHistory, onCheckedChange = { clearHistory = it })
            GlassSwitchRow(title = "Cache, cookies & site data", checked = clearCookiesCache, onCheckedChange = { clearCookiesCache = it })
            GlassSwitchRow(title = "Saved passwords & autofill", checked = clearPasswords, onCheckedChange = { clearPasswords = it })
            GlassSwitchRow(title = "Download list records", checked = clearDownloads, onCheckedChange = { clearDownloads = it })
        }
    }
}

@Composable
fun HistoryDialog(
    historyList: List<HistoryItem>,
    onDismiss: () -> Unit,
    onItemClick: (HistoryItem) -> Unit,
    onDeleteItem: ((HistoryItem) -> Unit)? = null
) {
    var query by remember { mutableStateOf("") }
    val shown = remember(historyList, query) {
        if (query.isBlank()) historyList
        else historyList.filter { it.title.contains(query, true) || it.url.contains(query, true) }
    }
    GlassDialog(
        anchorBottom = true,
        title = "Browsing history",
        subtitle = "${historyList.size} pages",
        icon = Icons.Rounded.History,
        onDismiss = onDismiss,
        scrollable = false,
        footer = {
            GlassButton(text = "Close", onClick = onDismiss, modifier = Modifier.weight(1f), filled = true)
        }
    ) {
        GlassTextField(value = query, onValueChange = { query = it }, label = "Search history")
        Spacer(modifier = Modifier.height(10.dp))
        if (shown.isEmpty()) {
            OasisEmptyState(Icons.Rounded.History, if (historyList.isEmpty()) "No history yet." else "Nothing matches your search.")
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(shown) { item ->
                    OasisLinkRow(
                        title = item.title,
                        url = item.url,
                        onClick = { onItemClick(item) },
                        trailing = if (onDeleteItem != null) {
                            {
                                androidx.compose.material3.IconButton(onClick = { onDeleteItem(item) }, modifier = Modifier.size(36.dp)) {
                                    Icon(Icons.Rounded.Delete, contentDescription = "Remove", tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                                }
                            }
                        } else null
                    )
                }
            }
        }
    }
}

@Composable
fun BookmarksDialog(
    bookmarksList: List<BookmarkItem>,
    onDismiss: () -> Unit,
    onItemClick: (BookmarkItem) -> Unit,
    onDeleteItem: ((BookmarkItem) -> Unit)? = null
) {
    var query by remember { mutableStateOf("") }
    val shown = remember(bookmarksList, query) {
        if (query.isBlank()) bookmarksList
        else bookmarksList.filter { it.title.contains(query, true) || it.url.contains(query, true) }
    }
    GlassDialog(
        anchorBottom = true,
        title = "Bookmarks",
        subtitle = "${bookmarksList.size} saved",
        icon = Icons.Rounded.Bookmark,
        onDismiss = onDismiss,
        scrollable = false,
        footer = {
            GlassButton(text = "Close", onClick = onDismiss, modifier = Modifier.weight(1f), filled = true)
        }
    ) {
        if (bookmarksList.size > 5) {
            GlassTextField(value = query, onValueChange = { query = it }, label = "Search bookmarks")
            Spacer(modifier = Modifier.height(10.dp))
        }
        if (shown.isEmpty()) {
            OasisEmptyState(Icons.Rounded.Bookmark, if (bookmarksList.isEmpty()) "No bookmarks yet." else "Nothing matches your search.")
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(shown) { item ->
                    OasisLinkRow(
                        title = item.title,
                        url = item.url,
                        onClick = { onItemClick(item) },
                        trailing = if (onDeleteItem != null) {
                            {
                                androidx.compose.material3.IconButton(onClick = { onDeleteItem(item) }, modifier = Modifier.size(36.dp)) {
                                    Icon(Icons.Rounded.Delete, contentDescription = "Remove", tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                                }
                            }
                        } else null
                    )
                }
            }
        }
    }
}

@Composable
fun DownloadManagerDialog(
    downloadsList: List<BrowserDownloadItem>,
    onDismiss: () -> Unit,
    onWallpaperSet: (destinationPath: String) -> Unit,
    onOpen: (BrowserDownloadItem) -> Unit = {},
    onShare: (BrowserDownloadItem) -> Unit = {},
    onDelete: (BrowserDownloadItem) -> Unit = {}
) {
    val accent = glassAccent()
    val accent2 = glassAccent2()
    GlassDialog(
        anchorBottom = true,
        title = "Downloads",
        subtitle = "${downloadsList.size} item${if (downloadsList.size == 1) "" else "s"}",
        icon = Icons.Rounded.Download,
        onDismiss = onDismiss,
        footer = {
            GlassButton(text = "Close", onClick = onDismiss, modifier = Modifier.weight(1f), filled = true)
        }
    ) {
        if (downloadsList.isEmpty()) {
            OasisEmptyState(Icons.Rounded.Download, "No active or recent downloads.")
        } else {
            downloadsList.forEach { item ->
                GlassSection(title = item.fileName) {
                    if (item.isFailed) {
                        Text(
                            text = "This download did not finish.",
                            style = HandwritingTypography.labelMedium,
                            color = Color(0xFFFF8A80)
                        )
                        GlassButton(
                            text = "Remove from list",
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { onDelete(item) }
                        )
                    } else if (item.isComplete && !java.io.File(item.destinationPath).exists()) {
                        Text(
                            text = "The file is no longer on this phone.",
                            style = HandwritingTypography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                        )
                        GlassButton(
                            text = "Remove from list",
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { onDelete(item) }
                        )
                    } else if (item.isComplete) {
                        Text(
                            text = item.destinationPath,
                            style = HandwritingTypography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        // Actions depend on what the file is: everything can be opened, shared or deleted;
                        // only pictures can become the wallpaper.
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            GlassButton(
                                text = "Open",
                                filled = true,
                                modifier = Modifier.weight(1f),
                                onClick = { onOpen(item) }
                            )
                            GlassButton(
                                text = "Share",
                                modifier = Modifier.weight(1f),
                                onClick = { onShare(item) }
                            )
                            GlassButton(
                                text = "Delete",
                                tint = Color(0xFFFF7A70),
                                modifier = Modifier.weight(1f),
                                onClick = { onDelete(item) }
                            )
                        }
                        if (com.mucephei.app.util.isWallpaperImage(item.destinationPath)) {
                            GlassButton(
                                text = "Set as wallpaper",
                                tint = accent2,
                                modifier = Modifier.fillMaxWidth(),
                                onClick = { onWallpaperSet(item.destinationPath) }
                            )
                        }
                    } else {
                        LinearProgressIndicator(
                            progress = { (item.progress / 100f).coerceIn(0f, 1f) },
                            color = accent,
                            trackColor = Color.White.copy(alpha = 0.18f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                        )
                        Text(
                            text = "${item.progress}%",
                            style = HandwritingTypography.labelMedium,
                            color = accent
                        )
                    }
                }
            }
        }
    }
}

/** One collapsible settings group: a tappable header with a one-line summary, and the controls below when open. */
@Composable
private fun SettingsGroup(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    summary: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit
) {
    val accent = glassAccent()
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .glassCard(cornerRadius = 22.dp, emphasis = 0.5f)
            .clip(RoundedCornerShape(22.dp))
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggle)
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(22.dp))
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = HandwritingTypography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                Text(summary, style = HandwritingTypography.labelMedium, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(
                if (expanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
            )
        }
        androidx.compose.animation.AnimatedVisibility(visible = expanded) {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp)
            ) { content() }
        }
    }
}

/** A small "More options" switch inside a group, for the things most people never change. */
@Composable
private fun MoreToggle(open: Boolean, onToggle: () -> Unit) {
    GlassButton(
        text = if (open) "Fewer options" else "More options",
        onClick = onToggle,
        modifier = Modifier.fillMaxWidth()
    )
}

/**
 * Oasis settings, in one place: what used to be "Browser & Download Settings", "Toolbar Settings & Behavior" and the
 * Downloads window's own setting. Four groups, one open at a time, with the rarely used controls under "More options".
 */
@Composable
fun BrowserSettingsDialog(
    customDownloadDir: String,
    onDownloadDirChange: (String) -> Unit,
    customExtensionsStr: String,
    onExtensionsChange: (String) -> Unit,
    autoShowDownloadsMode: String,
    onAutoShowModeChange: (String) -> Unit,
    onOpenClearData: () -> Unit,
    disabledForever: Boolean,
    onDisabledForeverChange: (Boolean) -> Unit,
    orientation: String,
    onOrientationChange: (String) -> Unit,
    transparency: Float,
    onTransparencyChange: (Float) -> Unit,
    sizePreset: String,
    onSizePresetChange: (String) -> Unit,
    autoPopup: Boolean,
    onAutoPopupChange: (Boolean) -> Unit,
    suppressOnPageLoad: Boolean,
    onSuppressOnPageLoadChange: (Boolean) -> Unit,
    functionOrderStr: String,
    onFunctionOrderChange: (String) -> Unit,
    disabledFunctionsStr: String,
    onDisabledFunctionsChange: (String) -> Unit,
    showAskAiButton: Boolean = true,
    onShowAskAiButtonChange: (Boolean) -> Unit = {},
    showPageActionsButton: Boolean = true,
    onShowPageActionsButtonChange: (Boolean) -> Unit = {},
    openExternalApps: Boolean = true,
    onOpenExternalAppsChange: (Boolean) -> Unit = {},
    onDismiss: () -> Unit
) {
    val accent = glassAccent()
    var open by remember { mutableStateOf<String?>(null) }
    var moreDownloads by remember { mutableStateOf(false) }
    var moreToolbar by remember { mutableStateOf(false) }
    GlassDialog(
        anchorBottom = true,
        title = "Settings",
        icon = Icons.Rounded.Settings,
        onDismiss = onDismiss,
        footer = {
            GlassButton(text = "Done", onClick = onDismiss, modifier = Modifier.weight(1f), filled = true)
        }
    ) {
        val ctx = androidx.compose.ui.platform.LocalContext.current
        var isDefaultBrowser by remember { androidx.compose.runtime.mutableStateOf(com.mucephei.app.util.DefaultBrowser.isDefault(ctx)) }
        GlassSection(title = "Default browser", icon = Icons.Rounded.Language) {
            Text(
                text = if (isDefaultBrowser) "Oasis opens the web links you tap in other apps."
                else "Let Oasis open the web links you tap in other apps.",
                style = HandwritingTypography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f)
            )
            if (!isDefaultBrowser) {
                GlassButton(
                    text = "Set Oasis as default",
                    icon = Icons.Rounded.Language,
                    filled = true,
                    onClick = {
                        com.mucephei.app.util.DefaultBrowser.request(ctx)
                        isDefaultBrowser = com.mucephei.app.util.DefaultBrowser.isDefault(ctx)
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // ---- Floating buttons ----
        GlassSection(title = "Floating buttons", icon = Icons.Rounded.AutoAwesome) {
            GlassSwitchRow(
                title = "Show the floating Ask AI button",
                subtitle = "The pill over a web page. Drag its grip to move it. \"Ask AI\" is in the \u22EE menu when this is off.",
                checked = showAskAiButton,
                onCheckedChange = onShowAskAiButtonChange
            )
            GlassSwitchRow(
                title = "Show the page-actions button",
                subtitle = "One tap opens Reload, Find in page, Back and Share. Drag its grip to move it. They are in the \u22EE menu when this is off.",
                checked = showPageActionsButton,
                onCheckedChange = onShowPageActionsButtonChange
            )
        }

        // ---- Links to other apps ----
        GlassSection(title = "Links to other apps", icon = Icons.Rounded.OpenInNew) {
            GlassSwitchRow(
                title = "Open other apps when a page asks",
                subtitle = "Buttons such as \u201COpen in app\u201D, and links like tg:// or fb://, open the app, but only right after you tap. Off: they are ignored.",
                checked = openExternalApps,
                onCheckedChange = onOpenExternalAppsChange
            )
        }

        // ---- Downloads ----
        SettingsGroup(
            title = "Downloads",
            icon = Icons.Rounded.Download,
            summary = customDownloadDir.substringAfterLast('/').ifBlank { customDownloadDir },
            expanded = open == "downloads",
            onToggle = { open = if (open == "downloads") null else "downloads" }
        ) {
            val downloadsRoot = remember {
                android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS).absolutePath
            }
            val folderPicker = androidx.activity.compose.rememberLauncherForActivityResult(
                androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree()
            ) { uri ->
                if (uri != null) {
                    treeUriToPath(uri)?.let { onDownloadDirChange(it) }
                        ?: android.widget.Toast.makeText(ctx, "Pick a folder on internal storage or an SD card", android.widget.Toast.LENGTH_LONG).show()
                }
            }
            Text(
                text = "Saved to: $customDownloadDir",
                style = HandwritingTypography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                GlassButton(
                    text = "Downloads",
                    onClick = { onDownloadDirChange(downloadsRoot) },
                    filled = customDownloadDir == downloadsRoot,
                    modifier = Modifier.weight(1f)
                )
                GlassButton(
                    text = "Choose folder\u2026",
                    onClick = { folderPicker.launch(null) },
                    modifier = Modifier.weight(1.3f)
                )
            }
            Text("Open the Downloads window when a download starts", style = HandwritingTypography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
            val modes = listOf("ALWAYS" to "Always", "MIN_SIZE" to "Over 5 MB", "NEVER" to "Never")
            GlassSegmented(
                options = modes.map { it.second },
                selectedIndex = modes.indexOfFirst { it.first == autoShowDownloadsMode }.coerceAtLeast(0),
                onSelect = { onAutoShowModeChange(modes[it].first) }
            )
            MoreToggle(moreDownloads) { moreDownloads = !moreDownloads }
            if (moreDownloads) {
                GlassTextField(value = customDownloadDir, onValueChange = onDownloadDirChange, label = "Folder path")
                GlassTextField(value = customExtensionsStr, onValueChange = onExtensionsChange, label = "File types kept in Mu Cephei/Models")
                Text(
                    "Example: task, bin, gguf, litertlm, pte.",
                    style = HandwritingTypography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                )
            }
        }

        // ---- Selection toolbar ----
        SettingsGroup(
            title = "Selection toolbar",
            icon = Icons.Rounded.Tune,
            summary = if (disabledForever) "Off" else "Shows when you select text",
            expanded = open == "toolbar",
            onToggle = { open = if (open == "toolbar") null else "toolbar" }
        ) {
            GlassSwitchRow(
                title = "Show the toolbar",
                subtitle = "The actions bar that appears when you select text",
                checked = !disabledForever,
                onCheckedChange = { onDisabledForeverChange(!it) }
            )
            if (!disabledForever) {
                GlassSwitchRow(
                    title = "Open automatically",
                    subtitle = "As soon as you select text",
                    checked = autoPopup,
                    onCheckedChange = onAutoPopupChange
                )
                Text("Layout", style = HandwritingTypography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                GlassSegmented(
                    options = listOf("Horizontal scroll", "Vertical list"),
                    selectedIndex = if (orientation == "VERTICAL") 1 else 0,
                    onSelect = { onOrientationChange(if (it == 1) "VERTICAL" else "HORIZONTAL") }
                )
                Text("Size", style = HandwritingTypography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                val sizes = listOf("SMALL", "MEDIUM", "LARGE")
                GlassSegmented(
                    options = sizes.map { it.lowercase().replaceFirstChar { c -> c.uppercase() } },
                    selectedIndex = sizes.indexOf(sizePreset).coerceAtLeast(0),
                    onSelect = { onSizePresetChange(sizes[it]) }
                )
                MoreToggle(moreToolbar) { moreToolbar = !moreToolbar }
                if (moreToolbar) {
                    Text("Opacity", style = HandwritingTypography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    val transOptions = listOf("Opaque" to 1.0f, "Semi" to 0.85f, "Glass" to 0.6f)
                    GlassSegmented(
                        options = transOptions.map { it.first },
                        selectedIndex = transOptions.indexOfFirst { it.second == transparency }.coerceAtLeast(0),
                        onSelect = { onTransparencyChange(transOptions[it].second) }
                    )
                    GlassSwitchRow(
                        title = "Wait for the page to load",
                        subtitle = "Don't open while a page is still loading",
                        checked = suppressOnPageLoad,
                        onCheckedChange = onSuppressOnPageLoadChange
                    )
                    // ---- Quick functions ----
                    GlassSection(
                        title = "Quick functions",
                        icon = Icons.Rounded.Tune,
                        description = "Tick to show, use the arrows to reorder."
                    ) {
                        val allFuncKeys = listOf("ask_ai", "new_note", "append_note", "summarize", "analyze", "define", "search_oasis")
                        val funcNames = mapOf(
                            "ask_ai" to "Ask AI",
                            "summarize" to "Haven: Summarize",
                            "analyze" to "Haven: Analyze",
                            "define" to "Haven: Define",
                            "new_note" to "New Note",
                            "append_note" to "Append to Note",
                            "search_oasis" to "Search Oasis"
                        )
                        var currentOrder by remember(functionOrderStr) {
                            mutableStateOf(functionOrderStr.split(",").map { it.trim() }.filter { it.isNotBlank() })
                        }
                        var disabledSet by remember(disabledFunctionsStr) {
                            mutableStateOf(disabledFunctionsStr.split(",").map { it.trim() }.filter { it.isNotBlank() }.toSet())
                        }
                        val activeList = (currentOrder + (allFuncKeys - currentOrder)).distinct()
                        activeList.forEachIndexed { index, key ->
                            val isEnabled = key !in disabledSet
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color.White.copy(alpha = 0.06f))
                                    .padding(start = 4.dp, end = 2.dp)
                            ) {
                                Checkbox(
                                    checked = isEnabled,
                                    onCheckedChange = { checked ->
                                        val newDisabled = if (checked) disabledSet - key else disabledSet + key
                                        disabledSet = newDisabled
                                        onDisabledFunctionsChange(newDisabled.joinToString(","))
                                    },
                                    colors = CheckboxDefaults.colors(checkedColor = accent)
                                )
                                Text(
                                    funcNames[key] ?: key,
                                    style = HandwritingTypography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (isEnabled) 1f else 0.5f),
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    enabled = index > 0,
                                    onClick = {
                                        val mutable = activeList.toMutableList()
                                        val item = mutable.removeAt(index)
                                        mutable.add(index - 1, item)
                                        currentOrder = mutable
                                        onFunctionOrderChange(currentOrder.joinToString(","))
                                    },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(Icons.Rounded.ArrowUpward, contentDescription = "Move up", tint = accent, modifier = Modifier.size(18.dp))
                                }
                                IconButton(
                                    enabled = index < activeList.size - 1,
                                    onClick = {
                                        val mutable = activeList.toMutableList()
                                        val item = mutable.removeAt(index)
                                        mutable.add(index + 1, item)
                                        currentOrder = mutable
                                        onFunctionOrderChange(currentOrder.joinToString(","))
                                    },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(Icons.Rounded.ArrowDownward, contentDescription = "Move down", tint = accent, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }

                }
            }
        }

        // ---- Browsing ----
        run {
            var engine by remember { mutableStateOf(OasisSearch.engine(ctx)) }
            var blockPopups by remember { mutableStateOf(OasisSearch.blockPopups(ctx)) }
            SettingsGroup(
                title = "Browsing",
                icon = Icons.Rounded.Language,
                summary = engine.label + if (blockPopups) " \u00B7 pop-ups blocked" else "",
                expanded = open == "browsing",
                onToggle = { open = if (open == "browsing") null else "browsing" }
            ) {
                Text(
                    "Search engine for the address bar",
                    style = HandwritingTypography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                )
                OasisSearch.Engine.values().toList().chunked(3).forEach { rowEngines ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        rowEngines.forEach { e ->
                            GlassButton(
                                text = e.label,
                                onClick = { engine = e; OasisSearch.setEngine(ctx, e) },
                                modifier = Modifier.weight(1f),
                                filled = e == engine
                            )
                        }
                    }
                }
                GlassSwitchRow(
                    title = "Block pop-ups",
                    subtitle = "Stops pages from opening windows you didn\u2019t ask for. Turn off if a sign-in window won\u2019t open.",
                    checked = blockPopups,
                    onCheckedChange = { blockPopups = it; OasisSearch.setBlockPopups(ctx, it) }
                )
            }
        }

        // ---- Privacy ----
        SettingsGroup(
            title = "Privacy",
            icon = Icons.Rounded.Delete,
            summary = "Clear history, cookies and site data",
            expanded = open == "privacy",
            onToggle = { open = if (open == "privacy") null else "privacy" }
        ) {
            GlassButton(
                text = "Clear browsing data\u2026",
                icon = Icons.Rounded.Delete,
                tint = Color(0xFFFF7A70),
                modifier = Modifier.fillMaxWidth(),
                onClick = onOpenClearData
            )
        }
    }
}

@Composable
fun AddSpeedDialDialog(
    initialTitle: String,
    initialUrl: String,
    onDismiss: () -> Unit,
    onConfirm: (title: String, url: String, subtitle: String) -> Unit
) {
    var title by remember { mutableStateOf(initialTitle) }
    var url by remember { mutableStateOf(initialUrl) }
    var subtitle by remember { mutableStateOf("") }
    GlassDialog(
        anchorBottom = true,
        title = "Add to Speed Dial",
        icon = Icons.Rounded.AddCircleOutline,
        onDismiss = onDismiss,
        footer = {
            GlassButton(text = "Cancel", onClick = onDismiss, modifier = Modifier.weight(1f))
            GlassButton(
                text = "Add",
                icon = Icons.Rounded.Add,
                filled = true,
                enabled = url.isNotBlank(),
                modifier = Modifier.weight(1f),
                onClick = { if (url.isNotBlank()) onConfirm(title, url, subtitle) }
            )
        }
    ) {
        GlassSection(title = "The page", icon = Icons.Rounded.AddCircleOutline) {
            GlassTextField(value = title, onValueChange = { title = it }, label = "Title (e.g. Google Scholar)")
            GlassTextField(value = url, onValueChange = { url = it }, label = "Website URL")
            GlassTextField(value = subtitle, onValueChange = { subtitle = it }, label = "Description (optional)")
        }
    }
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun AddSpeedDialDialogPreview() {
    AddSpeedDialDialog(
        initialTitle = "Google",
        initialUrl = "https://google.com",
        onDismiss = {},
        onConfirm = { _, _, _ -> }
    )
}



/** Turns a folder the user picked (a document-tree URI) into a real path, for the local volumes. */
private fun treeUriToPath(uri: android.net.Uri): String? {
    return try {
        val docId = android.provider.DocumentsContract.getTreeDocumentId(uri)
        val (volume, rest) = docId.split(":", limit = 2).let { it[0] to it.getOrElse(1) { "" } }
        val base = if (volume.equals("primary", true)) {
            android.os.Environment.getExternalStorageDirectory().absolutePath
        } else {
            "/storage/$volume"
        }
        if (rest.isBlank()) base else "$base/$rest"
    } catch (e: Exception) {
        null
    }
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun OasisLinkRowPreview() {
    OasisLinkRow(
        title = "Preview",
        url = "https://example.com",
        onClick = {}
    )
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun OasisEmptyStatePreview() {
    OasisEmptyState(
        icon = androidx.compose.material.icons.Icons.Default.Add,
        message = "Preview"
    )
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun AiActionsDialogPreview() {
    AiActionsDialog(
        selectedText = "Preview",
        onDismiss = {},
        onSaveAsNote = {},
        onSendToHaven = {},
        onSummarize = {},
        onDefine = {},
        onExplain = {}
    )
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun TabsSwitcherDialogPreview() {
    TabsSwitcherDialog(
        tabsList = listOf(com.mucephei.app.ui.screens.oasis.BrowserTab(url = "https://example.com", title = "Example"), com.mucephei.app.ui.screens.oasis.BrowserTab()),
        activeTabId = "preview-id",
        onDismiss = {},
        onNewTab = {},
        onSelectTab = {},
        onCloseTab = {}
    )
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun ClearBrowsingDataDialogPreview() {
    ClearBrowsingDataDialog(
        onDismiss = {},
        onConfirmClear = { _, _, _, _ -> }
    )
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun HistoryDialogPreview() {
    HistoryDialog(
        historyList = listOf(com.mucephei.app.ui.screens.oasis.HistoryItem(url = "https://example.com", title = "Example")),
        onDismiss = {},
        onItemClick = {}
    )
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun BookmarksDialogPreview() {
    BookmarksDialog(
        bookmarksList = listOf(com.mucephei.app.ui.screens.oasis.BookmarkItem(url = "https://example.com", title = "Example")),
        onDismiss = {},
        onItemClick = {}
    )
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun DownloadManagerDialogPreview() {
    DownloadManagerDialog(
        downloadsList = listOf(com.mucephei.app.ui.screens.oasis.BrowserDownloadItem(url = "https://example.com/file.pdf", fileName = "file.pdf", mimeType = "application/pdf", progress = 40, destinationPath = "")),
        onDismiss = {},
        onWallpaperSet = {}
    )
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun SettingsGroupPreview() {
    SettingsGroup(
        title = "Preview",
        icon = androidx.compose.material.icons.Icons.Default.Add,
        summary = "Preview",
        expanded = true,
        onToggle = {},
        content = {}
    )
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun MoreTogglePreview() {
    MoreToggle(
        open = true,
        onToggle = {}
    )
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun BrowserSettingsDialogPreview() {
    BrowserSettingsDialog(
        customDownloadDir = "Preview",
        onDownloadDirChange = {},
        customExtensionsStr = "Preview",
        onExtensionsChange = {},
        autoShowDownloadsMode = "Preview",
        onAutoShowModeChange = {},
        onOpenClearData = {},
        disabledForever = false,
        onDisabledForeverChange = {},
        orientation = "Preview",
        onOrientationChange = {},
        transparency = 0.5f,
        onTransparencyChange = {},
        sizePreset = "Preview",
        onSizePresetChange = {},
        autoPopup = false,
        onAutoPopupChange = {},
        suppressOnPageLoad = false,
        onSuppressOnPageLoadChange = {},
        functionOrderStr = "Preview",
        onFunctionOrderChange = {},
        disabledFunctionsStr = "Preview",
        onDisabledFunctionsChange = {},
        onDismiss = {}
    )
}

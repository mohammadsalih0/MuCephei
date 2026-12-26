@file:Suppress("DEPRECATION", "ClickableViewAccessibility")
package com.mucephei.app.ui.screens

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Explore
import com.mucephei.app.ui.components.MovableFloating
import com.mucephei.app.ui.components.LocalAskAi
import com.mucephei.app.ui.components.AskAiRequest
import com.mucephei.app.ui.components.AskAiDocument
import com.mucephei.app.ai.AskAiHistoryStore
import android.app.Activity
import android.content.Context
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.WebViewDatabase
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import androidx.core.view.WindowCompat
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.mucephei.app.data.model.MediaItem
import com.mucephei.app.data.model.MediaItemType
import com.mucephei.app.data.model.MediaMetadata
import com.mucephei.app.data.model.Note
import com.mucephei.app.data.repository.NoteRepository
import com.mucephei.app.ui.components.ImageSelectionToolbar
import com.mucephei.app.ui.components.TextSelectionToolbar
import com.mucephei.app.ui.screens.oasis.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.URL

/**
 * Oasis Screen: Feature-rich Web Browser adhering to all user specifications:
 * - Multiple tab support with speed dial default (10 academic entries)
 * - Address bar click selects entire address by default, backspace delete, and clear "x"
 * - Dynamic Search vs Go button and keyboard Enter navigation
 * - Scroll down expands vertically (top system bar disappears and browser claims space)
 * - Direct model file downloads (.task, .bin, .gguf, .litertlm) into Downloads/Mu Cephei/Models
 * - Comprehensive clearing of history, passwords, downloads, cache, and cookies
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Oasis(
    pagerState: androidx.compose.foundation.pager.PagerState,
    repository: NoteRepository,
    initialWebUrl: String? = null,
    openRequest: OasisOpenRequest? = null,
    onNavigateToHaven: (HavenRequest) -> Unit = {},
    onWallpaperChanged: (String?, Float) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences("oasis_browser_prefs", Context.MODE_PRIVATE) }
    val gson = remember { Gson() }

    val activity = context as? Activity
    val window = activity?.window
    val insetsController = remember(window) {
        window?.let {
            WindowCompat.getInsetsController(it, it.decorView).apply {
                systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        }
    }

    // Tabs Management & Persistence
    var tabsList by remember {
        val savedJson = prefs.getString("open_tabs_json", null)
        val restoredTabs: List<BrowserTab>? = parseTabs(savedJson)

        val initialList = if (!restoredTabs.isNullOrEmpty()) {
            // A pop-up that was open when the app closed has no page worth restoring: it comes back as a Speed Dial.
            restoredTabs.map { if (it.url == "about:blank") BrowserTab(id = it.id, url = "", title = "Speed Dial") else it }
        } else {
            val initialTab = BrowserTab(url = initialWebUrl ?: "", title = if (initialWebUrl != null) "Web" else "Speed Dial")
            listOf(initialTab)
        }
        mutableStateOf(initialList)
    }

    var activeTabId by remember {
        val savedActiveId = prefs.getString("active_tab_id", null)
        val initialActive = if (savedActiveId != null && tabsList.any { it.id == savedActiveId }) {
            savedActiveId
        } else {
            tabsList.first().id
        }
        mutableStateOf(initialActive)
    }
    val activeTab = tabsList.find { it.id == activeTabId } ?: tabsList.first()
    var currentUrl by remember { mutableStateOf(activeTab.url) }

    var addressInputState by remember(activeTabId, activeTab.url) {
        mutableStateOf(TextFieldValue(text = activeTab.url, selection = TextRange.Zero))
    }
    var pageTitle by remember { mutableStateOf(activeTab.title) }
    var isLoading by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }

    var canGoBack by remember { mutableStateOf(false) }
    var canGoForward by remember { mutableStateOf(false) }

    // Persistent History & Bookmarks via Gson
    var historyList by remember {
        mutableStateOf(parseHistory(prefs.getString("history_json", null)) ?: emptyList())
    }

    var bookmarksList by remember {
        mutableStateOf(parseBookmarks(prefs.getString("bookmarks_json", null)) ?: emptyList())
    }

    var speedDialList by remember {
        val json = prefs.getString("speed_dial_json", null)
        // An empty list means the user removed every entry; an empty result from a non-empty text means it was unreadable.
        val restored: List<SpeedDialItem>? = parseSpeedDial(json)?.takeIf { it.isNotEmpty() || json.orEmpty().length <= 4 }
        mutableStateOf(restored ?: academicSpeedDialEntries)
    }

    LaunchedEffect(historyList) {
        prefs.edit().putString("history_json", gson.toJson(historyList)).apply()
    }

    LaunchedEffect(bookmarksList) {
        prefs.edit().putString("bookmarks_json", gson.toJson(bookmarksList)).apply()
    }

    LaunchedEffect(speedDialList) {
        prefs.edit().putString("speed_dial_json", gson.toJson(speedDialList)).apply()
    }

    // The downloads list survives restarts. A download that was still running when the app closed cannot continue,
    // so it comes back marked as failed instead of stuck at a percentage.
    var downloadsList by remember {
        mutableStateOf(
            try {
                val json = context.getSharedPreferences("oasis_browser_prefs", Context.MODE_PRIVATE).getString("downloads_json", null)
                if (json.isNullOrBlank()) emptyList()
                else (parseDownloads(json) ?: emptyList())
                    .map { if (!it.isComplete) it.copy(isFailed = true) else it }
            } catch (e: Exception) {
                emptyList<BrowserDownloadItem>()
            }
        )
    }
    // Saved when an entry is added, finishes or fails (not on every progress tick).
    LaunchedEffect(downloadsList.map { Triple(it.id, it.isComplete, it.isFailed) }) {
        kotlinx.coroutines.delay(400)
        context.getSharedPreferences("oasis_browser_prefs", Context.MODE_PRIVATE).edit()
            .putString("downloads_json", com.google.gson.Gson().toJson(downloadsList.take(100))).apply()
    }

    // Downloads run on background threads; every change to the list goes through the main thread, one at a time, so
    // two downloads finishing together can no longer overwrite each other's progress.
    val mainHandler = remember { android.os.Handler(android.os.Looper.getMainLooper()) }
    fun updateDownload(id: String, change: (BrowserDownloadItem) -> BrowserDownloadItem) {
        mainHandler.post { downloadsList = downloadsList.map { if (it.id == id) change(it) else it } }
    }
    val downloadJobs = remember { mutableMapOf<String, kotlinx.coroutines.Job>() }

    val systemDownloadsPath = remember {
        android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS).absolutePath
    }
    var customDownloadDir by remember {
        // The old default was the app's private folder; treat that (and "nothing saved") as "use Downloads".
        val legacy = context.getExternalFilesDir(null)?.absolutePath ?: context.filesDir.absolutePath
        val saved = prefs.getString("download_dir", null)
        mutableStateOf(if (saved.isNullOrBlank() || saved == legacy) systemDownloadsPath else saved)
    }
    // Falls back to the app's own folder if the chosen one cannot be written (no storage permission yet).
    fun writableDir(dir: File): File {
        if (isReallyWritable(dir)) return dir
        return File(context.getExternalFilesDir(null) ?: context.filesDir, "Downloads").apply { mkdirs() }
    }
    var customExtensionsStr by remember { mutableStateOf(prefs.getString("custom_extensions", "task,bin,gguf,litertlm,pte,zip") ?: "task,bin,gguf,litertlm,pte,zip") }

    // Dialogs states
    var showHistoryDialog by remember { mutableStateOf(false) }
    var showBookmarksDialog by remember { mutableStateOf(false) }
    var showDownloadsDialog by remember { mutableStateOf(false) }
    var showSettingsDialog by remember { mutableStateOf(false) }
    var showAiActionsDialog by remember { mutableStateOf(false) }
    var showTabsDialog by remember { mutableStateOf(false) }
    var showClearDataDialog by remember { mutableStateOf(false) }
    var showAddSpeedDialDialog by remember { mutableStateOf(false) }
    var initialSpeedDialTitle by remember { mutableStateOf("") }
    var initialSpeedDialUrl by remember { mutableStateOf("") }
    var autoShowDownloadsMode by remember { mutableStateOf(prefs.getString("auto_show_downloads", "ALWAYS") ?: "ALWAYS") }

    var toolbarDisabledForever by remember { mutableStateOf(prefs.getBoolean("toolbar_disabled_forever", false)) }
    var toolbarOrientation by remember { mutableStateOf(prefs.getString("toolbar_orientation", "HORIZONTAL") ?: "HORIZONTAL") }
    var toolbarTransparency by remember { mutableStateOf(prefs.getFloat("toolbar_transparency", 0.95f)) }
    var toolbarAutoPopup by remember { mutableStateOf(prefs.getBoolean("toolbar_auto_popup", true)) }
    var toolbarSuppressOnPageLoad by remember { mutableStateOf(prefs.getBoolean("toolbar_suppress_on_page_load", true)) }
    var toolbarSize by remember { mutableStateOf(prefs.getString("toolbar_size", "MEDIUM") ?: "MEDIUM") }
    var toolbarFunctionOrderStr by remember { mutableStateOf(prefs.getString("toolbar_function_order", "ask_ai,new_note,append_note,summarize,analyze,define,search_oasis") ?: "ask_ai,new_note,append_note,summarize,analyze,define,search_oasis") }
    var toolbarDisabledFunctionsStr by remember { mutableStateOf(prefs.getString("toolbar_disabled_functions", "") ?: "") }
    // The floating "Ask AI" pill over a page (Settings > Ask AI button). "Ask AI" stays in the \u22EE menu either way.
    var showFloatingAskAi by remember { mutableStateOf(prefs.getBoolean("show_floating_ask_ai", true)) }
    // The page-actions button (Reload, Find in page, Back, Share). When it is off those actions live in the menu.
    var showPageActionsFab by remember { mutableStateOf(prefs.getBoolean("show_page_actions_fab", true)) }

    var selectedText by remember { mutableStateOf("") }
    var selectedTextToolbarVisible by remember { mutableStateOf(false) }
    var selectedImageUrl by remember { mutableStateOf("") }
    var imageToolbarVisible by remember { mutableStateOf(false) }
    var dismissedText by remember { mutableStateOf("") }
    var dismissedImageUrl by remember { mutableStateOf("") }

    // WebView & SwipeRefreshLayout cache map per tab ID
    val webViewsMap = remember { mutableMapOf<String, WebView>() }

    // "Ask AI": read the page's text when the sheet opens; the question then picks the relevant parts.
    val askAi = LocalAskAi.current
    // navigateTo is declared further down; the sheet's "Search in Oasis" reaches it through this holder.
    val oasisSearchHook = remember { mutableStateOf<(String) -> Unit>({}) }
    fun openAskAi(selection: String?) {
        // The live URL of the page on screen: the same page later brings its conversation back.
        val pageUrl = webViewsMap[activeTabId]?.url?.takeIf { it.isNotBlank() } ?: currentUrl
        val title = pageTitle
        askAi?.open(
            AskAiRequest(
                sourceLabel = "Page \u00B7 " + pageTitle.ifBlank { "web page" },
                historyKey = AskAiHistoryStore.keyFor(pageUrl),
                sourceUrl = pageUrl,
                onContinueInHaven = { turns ->
                    onNavigateToHaven(HavenRequest.ImportConversation(title = title, turns = turns))
                },
                onHavenAction = { kind, text ->
                    onNavigateToHaven(
                        when (kind) {
                            "summarize" -> HavenRequest.Summarize(text, title)
                            "analyze" -> HavenRequest.AnalyzeNote(title = title, bodyText = text)
                            else -> HavenRequest.Define(text)
                        }
                    )
                },
                onSearchInOasis = { q -> oasisSearchHook.value(q) },
                suggestions = listOf(
                    "Summarize this page",
                    "What are the key points?",
                    "Any dates, names or numbers?",
                    "What is the author\u2019s main claim?"
                ),
                focusText = selection?.takeIf { it.isNotBlank() },
                loader = {
                    // evaluateJavascript must run on the main thread, and a page that never answers (frozen tab,
                    // renderer crash) must not leave the sheet loading forever.
                    withContext(Dispatchers.Main) {
                        kotlinx.coroutines.withTimeoutOrNull(8_000L) {
                            kotlinx.coroutines.suspendCancellableCoroutine<List<AskAiDocument>> { cont ->
                                val wv = webViewsMap[activeTabId]
                                if (wv == null) {
                                    cont.resumeWith(Result.success(emptyList()))
                                } else {
                                    try {
                                        wv.evaluateJavascript(readablePageTextJs) { raw ->
                                            val text = parseJsString(gson, raw)
                                            if (cont.isActive) cont.resumeWith(
                                                Result.success(
                                                    if (text.isBlank()) emptyList()
                                                    else listOf(AskAiDocument(pageTitle.ifBlank { "Web page" }, text))
                                                )
                                            )
                                        }
                                    } catch (e: Exception) {
                                        if (cont.isActive) cont.resumeWith(Result.success(emptyList()))
                                    }
                                }
                            }
                        } ?: emptyList()
                    }
                }
            )
        )
    }
    val swipeRefreshLayoutsMap: MutableMap<String, androidx.swiperefreshlayout.widget.SwipeRefreshLayout> = remember { mutableMapOf() }
    // Per tab: did the touch start inside a scrollable element that is not at its top (an inner scroller)?
    val innerScrollMap: MutableMap<String, Boolean> = remember { mutableMapOf() }
    // When something inside the page (any element, any depth) last scrolled, and where the touch started.
    val lastScrollMs: MutableMap<String, Long> = remember { mutableMapOf() }
    val touchStartY: MutableMap<String, Float> = remember { mutableMapOf() }
    // True once the PAGE itself has scrolled since the finger last went down. A pull that merely continues a scroll
    // which reached the top must never count as "pull to refresh".
    val scrolledThisGesture: MutableMap<String, Boolean> = remember { mutableMapOf() }
    // When the user last touched each page: a page may only open another app soon after a tap, not on its own.
    val lastTouchMs: MutableMap<String, Long> = remember { mutableMapOf() }
    var openExternalApps by remember { mutableStateOf(prefs.getBoolean("open_external_apps", true)) }
    // Tabs opened by pages themselves (window.open, target=_blank, OAuth/share pop-ups): handled further down.
    val newTabOpener = remember { mutableStateOf<(String) -> Unit>({}) }
    // Address bar focus: lets a touch on the page (scroll, swipe, tap) collapse the expanded address bar.
    val addressBarFocused = remember { mutableStateOf(false) }
    val webTouchHandler = remember { mutableStateOf<() -> Unit>({}) }
    // Pop-ups opened by a page (OAuth/login windows). popupId -> id of the tab that opened it. The popup keeps a
    // real link to its opener (window.opener / postMessage / window.close), so the opener must stay alive.
    val popupOpeners = remember { androidx.compose.runtime.mutableStateMapOf<String, String>() }
    val windowCloser = remember { mutableStateOf<(String) -> Unit>({}) }
    // Everything the page can ask the browser for (file picker, camera, dialogs, fullscreen video, find bar...).
    val host = remember {
        OasisHost().apply { desktopTabs.addAll(prefs.getStringSet("desktop_tabs", emptySet()) ?: emptySet()) }
    }
    // Recently closed tabs, newest first, for "Reopen closed tab".
    val closedTabs = remember { androidx.compose.runtime.mutableStateListOf<Pair<String, String>>() }
    val fileChooserLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()
    ) { r ->
        val cb = host.fileCallback
        host.fileCallback = null
        cb?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(r.resultCode, r.data))
    }
    host.launchChooser = { fileChooserLauncher.launch(it) }
    var pendingRuntime by remember { mutableStateOf<(() -> Unit)?>(null) }
    val runtimePermLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()
    ) {
        val next = pendingRuntime
        pendingRuntime = null
        next?.invoke()
    }
    fun hasPermission(perm: String) =
        androidx.core.content.ContextCompat.checkSelfPermission(context, perm) == android.content.pm.PackageManager.PERMISSION_GRANTED
    /** Asks Android for [perms] when needed, then runs [done] (which should check what was actually granted). */
    fun withRuntimePermissions(perms: List<String>, done: () -> Unit) {
        val missing = perms.filter { !hasPermission(it) }
        // One Android permission dialog at a time; a second site request is answered right away (and denied by `done`).
        if (missing.isEmpty() || pendingRuntime != null) done() else { pendingRuntime = done; runtimePermLauncher.launch(missing.toTypedArray()) }
    }
    // Bumped when a page's renderer process dies, so the tab gets a fresh WebView instead of staying blank.
    var renderGeneration by remember { mutableStateOf(0) }
    // When each tab was last on screen; the least recently used WebViews are released under memory pressure.
    val lastUsed: MutableMap<String, Long> = remember { mutableMapOf() }
    val primaryColorArgb = MaterialTheme.colorScheme.primary.toArgb()
    val surfaceColorArgb = MaterialTheme.colorScheme.surface.toArgb()

    /** Takes a page down completely: stops it, drops its callbacks, then releases it. */
    fun destroyWebView(wv: WebView) {
        try {
            wv.stopLoading()
            wv.onPause()
            wv.setOnTouchListener(null)
            wv.setOnLongClickListener(null)
            wv.setDownloadListener(null)
            wv.removeJavascriptInterface("OasisBlob")
            wv.removeJavascriptInterface("OasisScroll")
            wv.webChromeClient = null
            wv.webViewClient = WebViewClient()
            (wv.parent as? ViewGroup)?.removeView(wv)
            wv.removeAllViews()
            wv.destroy()
        } catch (_: Exception) { }
    }

    /** Forgets everything kept per tab once the tab is gone. */
    fun forgetTab(id: String) {
        lastUsed.remove(id); innerScrollMap.remove(id); lastScrollMs.remove(id); touchStartY.remove(id); scrolledThisGesture.remove(id); lastTouchMs.remove(id)
        if (host.desktopTabs.remove(id)) prefs.edit().putStringSet("desktop_tabs", host.desktopTabs.toSet()).apply()
    }

    fun saveTabsToPrefs() {
        webViewsMap.forEach { (tabId, wv) ->
            tabsList.find { it.id == tabId }?.let {
                if (wv.scrollY > 0) {
                    it.scrollY = wv.scrollY
                }
            }
        }
        prefs.edit()
            .putString("open_tabs_json", gson.toJson(tabsList))
            .putString("active_tab_id", activeTabId)
            .apply()
    }

    LaunchedEffect(tabsList, activeTabId) {
        saveTabsToPrefs()
    }

    DisposableEffect(Unit) {
        onDispose {
            saveTabsToPrefs()
            // Oasis is leaving: release every page. A WebView holds its Activity, so one left behind leaks the
            // whole screen (and keeps playing audio) every time the Activity is recreated.
            host.release()
            downloadJobs.values.forEach { it.cancel() }
            downloadJobs.clear()
            mainHandler.removeCallbacksAndMessages(null)
            webViewsMap.values.toList().forEach { wv -> destroyWebView(wv) }
            webViewsMap.clear()
            swipeRefreshLayoutsMap.values.forEach { it.removeAllViews() }
            swipeRefreshLayoutsMap.clear()
            CookieManager.getInstance().flush()
        }
    }

    // REMOVED: LaunchedEffect to load initialWebUrl or handle tab URL navigation immediately.
    // WebViews are now only created on-demand inside the box/navigation UI flow.

    LaunchedEffect(activeTabId) {
        val tab = tabsList.find { it.id == activeTabId } ?: return@LaunchedEffect
        currentUrl = tab.url
        pageTitle = tab.title
        addressInputState = TextFieldValue(text = tab.url, selection = TextRange.Zero)
        val wv = webViewsMap[tab.id]
        if (wv != null) {
            canGoBack = wv.canGoBack()
            canGoForward = wv.canGoForward()
        } else {
            canGoBack = false
            canGoForward = false
        }
    }

    // Heavy pages (video feeds, maps, web apps) can each hold hundreds of MB. Keep a handful of live
    // WebViews; a released tab keeps its address and scroll position and simply reloads when selected.
    fun evictOldWebViews(keepId: String, maxLive: Int = 4) {
        while (webViewsMap.size >= maxLive) {
            val victim = webViewsMap.keys
                .filter { it != keepId && it != activeTabId && it !in popupOpeners.values }
                .minByOrNull { lastUsed[it] ?: 0L } ?: return
            webViewsMap[victim]?.let { wv ->
                tabsList.find { it.id == victim }?.let { if (wv.scrollY > 0) it.scrollY = wv.scrollY }
            }
            swipeRefreshLayoutsMap.remove(victim)?.removeAllViews()
            webViewsMap.remove(victim)?.let { destroyWebView(it) }
            lastUsed.remove(victim)
        }
    }

    /** A path that does not clash with an existing file or another download in progress: "name (1).ext", "name (2).ext"... */
    fun uniqueDestination(dir: File, name: String): File {
        val taken = downloadsList.filter { !it.isComplete && !it.isFailed }.map { it.destinationPath }.toSet()
        fun free(f: File) = !f.exists() && !File(f.path + ".part").exists() && f.absolutePath !in taken
        var candidate = File(dir, name)
        if (free(candidate)) return candidate
        val lower = name.lowercase()
        val compound = listOf(".tar.gz", ".tar.bz2", ".tar.xz").firstOrNull { lower.endsWith(it) }
        val dot = if (compound != null) name.length - compound.length else name.lastIndexOf('.')
        val base = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        var i = 1
        while (true) {
            candidate = File(dir, "$base ($i)$ext")
            if (free(candidate)) return candidate
            i++
        }
    }

    /** Shows [wv] as a desktop site (or back as a mobile one). The caller reloads the page. */
    fun applyDesktopMode(wv: WebView, on: Boolean) {
        wv.settings.userAgentString = if (on) host.desktopUa else host.mobileUa
        wv.settings.layoutAlgorithm = if (on) WebSettings.LayoutAlgorithm.NORMAL else WebSettings.LayoutAlgorithm.TEXT_AUTOSIZING
        wv.settings.useWideViewPort = true
        wv.settings.loadWithOverviewMode = true
    }

    /** Saves bytes the page produced itself (a blob: or data: link) as a normal download. */
    fun saveLocalDownload(bytes: ByteArray, mime: String?, suggestedName: String?) {
        val ext = mime?.let { android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(it) }
        val name = sanitizeFileName(
            suggestedName?.takeIf { it.isNotBlank() }
                ?: ("download-${System.currentTimeMillis() / 1000}" + if (ext != null) ".$ext" else "")
        )
        val dest = uniqueDestination(writableDir(File(customDownloadDir)), name)
        val item = BrowserDownloadItem(url = "local", fileName = dest.name, mimeType = mime ?: "", destinationPath = dest.absolutePath)
        downloadsList = listOf(item) + downloadsList
        if (autoShowDownloadsMode != "NEVER") showDownloadsDialog = true
        scope.launch(Dispatchers.IO) {
            try {
                dest.writeBytes(bytes)
                updateDownload(item.id) { it.copy(isComplete = true, progress = 100) }
                withContext(Dispatchers.Main) { Toast.makeText(context, "Downloaded: ${dest.name}", Toast.LENGTH_LONG).show() }
            } catch (e: Exception) {
                dest.delete()
                updateDownload(item.id) { it.copy(isFailed = true) }
                withContext(Dispatchers.Main) { Toast.makeText(context, "Download failed: ${e.localizedMessage}", Toast.LENGTH_LONG).show() }
            }
        }
    }

    // ---- Blobs: files and images that the page built itself --------------------------------------------------------
    val blobSessions = remember { java.util.concurrent.ConcurrentHashMap<String, BlobSession>() }

    fun startBlobSession(suggestedName: String?, waiter: kotlinx.coroutines.CompletableDeferred<File?>?): String {
        val now = System.currentTimeMillis()
        // Sessions whose page never finished would otherwise leave their half-written files behind.
        blobSessions.entries.removeAll { (_, v) ->
            if (now - v.createdAt > 600_000L) { v.file.delete(); v.waiter?.complete(null); true } else false
        }
        val token = java.util.UUID.randomUUID().toString()
        blobSessions[token] = BlobSession(File(context.cacheDir, "blob_$token.part"), suggestedName, waiter)
        return token
    }

    /** Moves a finished blob into the download folder and lists it with the other downloads. */
    fun finishBlobDownload(tmp: File, mime: String?, suggestedName: String?) {
        val ext = mime?.let { android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(it) }
        val name = sanitizeFileName(
            suggestedName?.takeIf { it.isNotBlank() }
                ?: ("download-${System.currentTimeMillis() / 1000}" + if (ext != null) ".$ext" else "")
        )
        val dest = uniqueDestination(writableDir(File(customDownloadDir)), name)
        val item = BrowserDownloadItem(url = "local", fileName = dest.name, mimeType = mime ?: "", destinationPath = dest.absolutePath)
        downloadsList = listOf(item) + downloadsList
        if (autoShowDownloadsMode != "NEVER") showDownloadsDialog = true
        scope.launch(Dispatchers.IO) {
            try {
                tmp.copyTo(dest, overwrite = true)
                tmp.delete()
                updateDownload(item.id) { it.copy(isComplete = true, progress = 100) }
                withContext(Dispatchers.Main) { Toast.makeText(context, "Downloaded: ${dest.name}", Toast.LENGTH_LONG).show() }
            } catch (e: Exception) {
                dest.delete()
                updateDownload(item.id) { it.copy(isFailed = true) }
                withContext(Dispatchers.Main) { Toast.makeText(context, "Download failed: ${e.localizedMessage}", Toast.LENGTH_LONG).show() }
            }
        }
    }

    fun blobFail(token: String) {
        val s = blobSessions.remove(token) ?: return
        s.file.delete()
        if (s.waiter != null) s.waiter.complete(null)
        else scope.launch(Dispatchers.Main) { Toast.makeText(context, "This download couldn\u2019t be saved", Toast.LENGTH_SHORT).show() }
    }

    /** One piece of a blob, in order, straight to disk: a large file never has to be held in memory. */
    fun blobChunk(token: String, index: Int, base64: String, last: Boolean, mime: String) {
        val s = blobSessions[token] ?: return
        try {
            if (index == 0) s.file.delete()
            if (base64.isNotEmpty()) s.file.appendBytes(android.util.Base64.decode(base64, android.util.Base64.DEFAULT))
            if (s.file.length() > 2L * 1024 * 1024 * 1024) throw java.io.IOException("too large")
        } catch (e: Exception) {
            blobFail(token)
            return
        }
        if (!last) return
        blobSessions.remove(token)
        if (s.waiter != null) s.waiter.complete(s.file)
        else scope.launch(Dispatchers.Main) { finishBlobDownload(s.file, mime.ifBlank { null }, s.suggestedName) }
    }

    /** Asks the page for a blob: address and waits for the file (images shown from a blob: cannot be fetched outside the page). */
    suspend fun fetchBlobFile(url: String): File? {
        val wv = webViewsMap[activeTabId] ?: return null
        val waiter = kotlinx.coroutines.CompletableDeferred<File?>()
        val token = startBlobSession(null, waiter)
        withContext(Dispatchers.Main) { wv.evaluateJavascript(blobReadJs(url, token, ""), null) }
        val file = kotlinx.coroutines.withTimeoutOrNull(30_000L) { waiter.await() }
        if (file == null) blobSessions.remove(token)?.file?.delete()
        return file
    }

    /** Saves a picture shown on the page: a web address (fetched as the page would, with its cookies and referrer), a data: or a blob: one. */
    suspend fun saveWebImage(imgUrl: String, dir: File): File? {
        if (imgUrl.startsWith("blob:")) {
            val f = fetchBlobFile(imgUrl) ?: return null
            return moveBlobImage(f, dir, null)
        }
        // WebView methods belong to the main thread.
        val (pageUrl, agent) = withContext(Dispatchers.Main) {
            val wv = webViewsMap[activeTabId]
            wv?.url to wv?.settings?.userAgentString
        }
        return saveImageFromUrl(context, imgUrl, dir, referer = pageUrl, userAgent = agent)
    }

    /**
     * A link that is not a web address (tg://, fb://, intent://, market://). It opens the other app only when the
     * setting is on AND the user has just touched the page; otherwise it is ignored, except that an intent:// link's
     * own web address is loaded instead.
     */
    fun handleAppLink(view: WebView?, request: android.webkit.WebResourceRequest?, url: String, tabId: String) {
        val fallback = externalFallbackUrl(url)
        val tapped = request?.hasGesture() == true || android.os.SystemClock.uptimeMillis() - (lastTouchMs[tabId] ?: 0L) < 1500L
        val intent = if (prefs.getBoolean("open_external_apps", true) && tapped) buildExternalIntent(url) else null
        if (intent == null) {
            if (!fallback.isNullOrBlank()) view?.loadUrl(fallback)
            return
        }
        try {
            context.startActivity(intent)
            Toast.makeText(context, "Opening in another app\u2026", Toast.LENGTH_SHORT).show()
        } catch (_: Exception) {
            if (!fallback.isNullOrBlank()) view?.loadUrl(fallback)
            else Toast.makeText(context, "No app found to open this link", Toast.LENGTH_SHORT).show()
        }
    }

    fun getOrCreateWebView(tab: BrowserTab, prebuilt: WebView? = null): WebView {
        if (!webViewsMap.containsKey(tab.id)) evictOldWebViews(tab.id)
        return webViewsMap.getOrPut(tab.id) {
            (prebuilt ?: WebView(context)).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                overScrollMode = WebView.OVER_SCROLL_IF_CONTENT_SCROLLS
                // Lets the system autofill service (and its fingerprint / face check) fill sign-in forms.
                if (android.os.Build.VERSION.SDK_INT >= 26) {
                    importantForAutofill = android.view.View.IMPORTANT_FOR_AUTOFILL_YES
                }
                isVerticalScrollBarEnabled = true
                isHorizontalScrollBarEnabled = true

                setOnScrollChangeListener { _, _, scrollY, _, oldScrollY ->
                    tab.scrollY = scrollY
                    if (scrollY != oldScrollY) scrolledThisGesture[tab.id] = true
                }

                var lastDownX = 0f
                var lastDownY = 0f
                setOnLongClickListener { _ ->
                    val hitResult = hitTestResult
                    // Photos on many sites are backgrounds, or sit under an invisible layer, so the hit test alone
                    // misses them: look at what is actually under the finger.
                    fun lookUpImageUnderFinger(linkFallback: String?) {
                        val density = resources.displayMetrics.density
                        val answered = java.util.concurrent.atomic.AtomicBoolean(false)
                        evaluateJavascript(imageUnderFingerJs(lastDownX / density, lastDownY / density)) { raw ->
                            val found = parseJsString(gson, raw).trim()
                            val isImage = found.startsWith("http://") || found.startsWith("https://") ||
                                found.startsWith("blob:") || found.startsWith("data:image/")
                            if (isImage && found != dismissedImageUrl && answered.compareAndSet(false, true)) {
                                selectedImageUrl = found
                                imageToolbarVisible = true
                            } else if (!isImage && !linkFallback.isNullOrBlank() && answered.compareAndSet(false, true)) {
                                host.linkUrl = linkFallback
                            }
                        }
                        // A page that never answers must not swallow the link menu.
                        if (!linkFallback.isNullOrBlank()) {
                            postDelayed({
                                if (answered.compareAndSet(false, true)) host.linkUrl = linkFallback
                            }, 700)
                        }
                    }
                    if (hitResult.type == WebView.HitTestResult.SRC_ANCHOR_TYPE) {
                        val link = hitResult.extra
                        if (!link.isNullOrBlank()) {
                            lookUpImageUnderFinger(link)
                            return@setOnLongClickListener true
                        }
                    }
                    if (hitResult.type == WebView.HitTestResult.IMAGE_TYPE || hitResult.type == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE) {
                        val url = hitResult.extra
                        if (!url.isNullOrBlank() && url != dismissedImageUrl) {
                            selectedImageUrl = url
                            imageToolbarVisible = true
                            true
                        } else {
                            false
                        }
                    } else {
                        // Not consumed, so text selection still starts; a picture found here gets its toolbar as well.
                        if (hitResult.type == WebView.HitTestResult.UNKNOWN_TYPE) lookUpImageUnderFinger(null)
                        false
                    }
                }

                var startTouchX = 0f
                var startTouchY = 0f
                var isHorizontalSwipe = false

                setOnTouchListener { v, event ->
                    val wv = v as WebView
                    when (event.action) {
                        MotionEvent.ACTION_DOWN -> {
                            webTouchHandler.value()
                            startTouchX = event.x
                            startTouchY = event.y
                            isHorizontalSwipe = false
                            val d = resources.displayMetrics.density
                            touchStartY[tab.id] = event.y
                            scrolledThisGesture[tab.id] = false
                            lastTouchMs[tab.id] = android.os.SystemClock.uptimeMillis()
                            lastDownX = event.x
                            lastDownY = event.y
                            wv.evaluateJavascript(
                                "(function(x,y){var e=document.elementFromPoint(x,y);" +
                                    "while(e){if(e.scrollTop>0)return true;" +
                                    "if(e.tagName==='IFRAME'||e.tagName==='VIDEO'||e.tagName==='CANVAS'||e.tagName==='TEXTAREA')return true;" +
                                    "e=e.parentElement||(e.getRootNode&&e.getRootNode().host)||null;}return false;})(" +
                                    (event.x / d) + "," + (event.y / d) + ")"
                            ) { innerScrollMap[tab.id] = it == "true" }
                        }
                        MotionEvent.ACTION_MOVE -> {
                            val dx = event.x - startTouchX
                            val dy = event.y - startTouchY
                            if (!canScrollVertically(-1) && dy > 0 && kotlin.math.abs(dy) > kotlin.math.abs(dx)) {
                                v.parent?.requestDisallowInterceptTouchEvent(false)
                            } else if (kotlin.math.abs(dx) > kotlin.math.abs(dy) && kotlin.math.abs(dx) > 30) {
                                isHorizontalSwipe = true
                                v.parent?.requestDisallowInterceptTouchEvent(true)
                            } else {
                                v.parent?.requestDisallowInterceptTouchEvent(true)
                            }
                        }
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                            lastTouchMs[tab.id] = android.os.SystemClock.uptimeMillis()
                            v.parent?.requestDisallowInterceptTouchEvent(false)
                            val dx = event.x - startTouchX
                            val dy = event.y - startTouchY
                            val threshold = 150f
                            // Only a finished gesture navigates (a cancelled one must not), and never while the page itself
                            // can still scroll sideways in that direction (zoomed pages, carousels, maps).
                            if (event.action == MotionEvent.ACTION_UP && isHorizontalSwipe &&
                                kotlin.math.abs(dx) > threshold && kotlin.math.abs(dx) > kotlin.math.abs(dy) &&
                                !wv.canScrollHorizontally(if (dx > 0) -1 else 1) && innerScrollMap[tab.id] != true
                            ) {
                                if (dx > 0) {
                                    // Swipe right -> go back
                                    if (wv.canGoBack()) {
                                        wv.goBack()
                                    }
                                } else {
                                    // Swipe left -> go forward
                                    if (wv.canGoForward()) {
                                        wv.goForward()
                                    }
                                }
                            }
                            if (!toolbarDisabledForever && toolbarAutoPopup) {
                                evaluateJavascript(extractTextJs) { result: String? ->
                                    val clean = parseJsString(gson, result).trim()
                                    // Only show toolbar if the user selected at least one full word / meaningful text
                                    if (clean.length < 2 || !clean.any { it.isLetterOrDigit() }) {
                                        dismissedText = ""
                                        selectedTextToolbarVisible = false
                                    } else if (clean != dismissedText) {
                                        selectedText = clean
                                        selectedTextToolbarVisible = true
                                    }
                                }
                            }
                        }
                    }
                    false
                }

                settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    databaseEnabled = true
                    setCacheMode(WebSettings.LOAD_DEFAULT)
                    loadWithOverviewMode = true
                    useWideViewPort = true
                    builtInZoomControls = true
                    displayZoomControls = false
                    allowFileAccess = true
                    allowContentAccess = false
                    setSupportZoom(true)
                    layoutAlgorithm = WebSettings.LayoutAlgorithm.TEXT_AUTOSIZING
                    // Look like regular mobile Chrome. The stock WebView user agent carries "; wv" and
                    // "Version/4.0", which sites such as TikTok and Google sign-in treat as an embedded
                    // browser and degrade or refuse.
                    userAgentString = userAgentString
                        .replace("; wv", "")
                        .replace(Regex("Version/\\d+\\.\\d+\\s"), "")
                    if (host.mobileUa.isEmpty()) {
                        host.mobileUa = userAgentString
                        host.desktopUa = desktopUserAgent(userAgentString)
                    }
                    // Passkeys are deliberately OFF. WEB_AUTHENTICATION_SUPPORT_FOR_BROWSER is meant for privileged
                    // browsers; in an ordinary app the system Credential Manager can refuse the request, and the
                    // resulting exception is thrown inside Chromium's native code (JniAndroid$UncaughtException),
                    // which kills the whole app process (onRenderProcessGone cannot catch it). Sites fall back to
                    // password / "Try another way" instead. See PASSKEY_OFF_JS below.
                    try {
                        if (androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.WEB_AUTHENTICATION)) {
                            androidx.webkit.WebSettingsCompat.setWebAuthenticationSupport(
                                this, androidx.webkit.WebSettingsCompat.WEB_AUTHENTICATION_SUPPORT_NONE
                            )
                        }
                    } catch (_: Throwable) { }
                    mediaPlaybackRequiresUserGesture = false
                    mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                    javaScriptCanOpenWindowsAutomatically = true
                    setSupportMultipleWindows(true)
                }

                if (tab.id in host.desktopTabs) applyDesktopMode(this, true)

                // blob: downloads and images: the page hands the bytes over in pieces, only against a token this browser issued.
                addJavascriptInterface(
                    OasisBlobBridge(
                        onChunk = { token, index, base64, last, mime -> blobChunk(token, index, base64, last, mime) },
                        onFail = { token -> blobFail(token) }
                    ),
                    "OasisBlob"
                )
                // Keep blobs reachable until the download has read them (runs before the page's own scripts when supported).
                try {
                    if (androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.DOCUMENT_START_SCRIPT)) {
                        androidx.webkit.WebViewCompat.addDocumentStartJavaScript(this, BLOB_HOOK_JS, setOf("*"))
                        // Tell pages there is no passkey / platform authenticator, so they do not offer the prompt.
                        androidx.webkit.WebViewCompat.addDocumentStartJavaScript(this, PASSKEY_OFF_JS, setOf("*"))
                    }
                } catch (_: Throwable) { }

                // Lets the page tell us when anything inside it scrolls (see the injected hook below).
                addJavascriptInterface(
                    OasisScrollBridge { lastScrollMs[tab.id] = android.os.SystemClock.uptimeMillis() },
                    "OasisScroll"
                )

                val cookieManager = CookieManager.getInstance()
                cookieManager.setAcceptCookie(true)
                cookieManager.setAcceptThirdPartyCookies(this, true)

                // The saved scroll position belongs to the page that was open when the app last ran. It is applied
                // once; later pages in the same tab must not be pushed down to it.
                var scrollRestored = false

                webViewClient = object : WebViewClient() {
                    // Adult-site block list: every request the page makes (the page itself, images, scripts, frames,
                    // redirects) is answered here, so a blocked host is never contacted, not even for a DNS lookup.
                    override fun shouldInterceptRequest(view: WebView?, request: android.webkit.WebResourceRequest?): android.webkit.WebResourceResponse? {
                        val uri = request?.url
                        if (uri != null && com.mucephei.app.safety.AdultHostFilter.isBlocked(uri)) {
                            return com.mucephei.app.safety.AdultHostFilter.blockedResponse(request.isForMainFrame)
                        }
                        return super.shouldInterceptRequest(view, request)
                    }

                    // Only web addresses load in the page. Apps' own links (tiktok://, fb://, tg://, intent://) never
                    // turn the tab into an error screen: they open the other app when the user tapped and has not
                    // switched that off in Settings, and are otherwise skipped (or sent to the page's web fallback).
                    override fun shouldOverrideUrlLoading(view: WebView?, request: android.webkit.WebResourceRequest?): Boolean {
                        val uri = request?.url ?: return false
                        return when (uri.scheme?.lowercase()) {
                            "http", "https", "about", "data", "blob", "javascript" -> false
                            // Local files only open when the user is already looking at one; a web page cannot send the tab there.
                            "file" -> view?.url?.startsWith("file:") != true
                            "intent" -> {
                                handleAppLink(view, request, uri.toString(), tab.id)
                                true
                            }
                            "mailto", "tel", "sms", "geo" -> {
                                try {
                                    context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, uri).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                                } catch (_: Exception) { }
                                true
                            }
                            // tg://, fb://, market:// and the like: another app, if the user asked for it (see handleAppLink)
                            else -> {
                                handleAppLink(view, request, uri.toString(), tab.id)
                                true
                            }
                        }
                    }

                    // A failed page used to stay blank. Show what happened and a way to try again.
                    override fun onReceivedError(view: WebView?, request: android.webkit.WebResourceRequest?, error: android.webkit.WebResourceError?) {
                        super.onReceivedError(view, request, error)
                        if (request?.isForMainFrame != true || view == null || error == null) return
                        val code = error.errorCode
                        // -1 is also what a load that was replaced by another one reports; -10 is an app link we skip on purpose.
                        if (code == WebViewClient.ERROR_UNKNOWN || code == WebViewClient.ERROR_UNSUPPORTED_SCHEME) return
                        val (headline, detail) = when (code) {
                            WebViewClient.ERROR_HOST_LOOKUP -> "This site can\u2019t be found" to "Check the address, or your connection."
                            WebViewClient.ERROR_CONNECT, WebViewClient.ERROR_IO -> "Can\u2019t reach this site" to "The server refused or dropped the connection."
                            WebViewClient.ERROR_TIMEOUT -> "The site took too long to respond" to "Try again in a moment."
                            WebViewClient.ERROR_TOO_MANY_REQUESTS -> "Too many requests" to "Wait a little and try again."
                            WebViewClient.ERROR_REDIRECT_LOOP -> "Too many redirects" to "The page keeps sending you in circles."
                            else -> "This page didn\u2019t load" to (error.description?.toString().orEmpty())
                        }
                        val failing = request.url.toString()
                        view.loadDataWithBaseURL(failing, oasisErrorHtml(failing, headline, detail), "text/html", "utf-8", failing)
                    }

                    // Never continue past a bad certificate; say so instead of showing nothing.
                    override fun onReceivedSslError(view: WebView?, handler: android.webkit.SslErrorHandler?, error: android.net.http.SslError?) {
                        handler?.cancel()
                        val failing = error?.url ?: return
                        if (view != null && (failing == view.url || failing == view.originalUrl)) {
                            view.loadDataWithBaseURL(
                                failing,
                                oasisErrorHtml(failing, "Your connection isn\u2019t private", "This site\u2019s security certificate can\u2019t be trusted, so the page was not opened."),
                                "text/html", "utf-8", failing
                            )
                        }
                    }

                    override fun onReceivedHttpAuthRequest(view: WebView?, handler: android.webkit.HttpAuthHandler?, hostName: String?, realm: String?) {
                        if (handler == null || tab.id != activeTabId || host.auth != null) { handler?.cancel(); return }
                        host.auth = OasisHost.AuthRequest(hostName.orEmpty(), realm, handler)
                    }

                    override fun onRenderProcessGone(view: WebView?, detail: android.webkit.RenderProcessGoneDetail?): Boolean {
                        // The page's renderer died (usually out of memory). Returning true keeps the app alive;
                        // the tab is rebuilt and reloads instead of staying blank.
                        val id = tab.id
                        view?.post {
                            swipeRefreshLayoutsMap.remove(id)?.removeAllViews()
                            webViewsMap.remove(id)?.let { destroyWebView(it) }
                            renderGeneration++
                        }
                        return true
                    }

                    override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                        super.onPageStarted(view, url, favicon)
                        view?.evaluateJavascript(BLOB_HOOK_JS, null)
                        view?.evaluateJavascript(PASSKEY_OFF_JS, null)
                        view?.evaluateJavascript("(function(){if(window.__oasisScrollHook)return;window.__oasisScrollHook=true;var t=0;window.addEventListener('scroll',function(){var n=Date.now();if(n-t>80){t=n;try{OasisScroll.s();}catch(e){}}},true);})();", null)
                        if (toolbarSuppressOnPageLoad) {
                            selectedTextToolbarVisible = false
                        }
                        url?.let {
                            tab.url = it
                            if (tab.id == activeTabId) {
                                currentUrl = it
                                if (!addressBarFocused.value) addressInputState = addressInputState.copy(text = it)
                            }
                        }
                        if (tab.id == activeTabId) {
                            isLoading = true
                            canGoBack = canGoBack()
                            canGoForward = canGoForward()
                        }
                    }

                    // Pages that change address without loading (single-page apps: YouTube, Maps, most web apps).
                    override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                        super.doUpdateVisitedHistory(view, url, isReload)
                        if (url.isNullOrBlank() || url.startsWith("data:")) return
                        tab.url = url
                        if (tab.id == activeTabId) {
                            currentUrl = url
                            if (!addressBarFocused.value) addressInputState = addressInputState.copy(text = url)
                            canGoBack = canGoBack()
                            canGoForward = canGoForward()
                        }
                    }

                    override fun onPageCommitVisible(view: WebView?, url: String?) {
                        super.onPageCommitVisible(view, url)
                        if (!scrollRestored && tab.scrollY > 0) {
                            view?.scrollTo(0, tab.scrollY)
                        }
                    }

                    override fun onPageFinished(view: WebView?, url: String?) {
                        super.onPageFinished(view, url)
                        // First sign-in page seen with no autofill service on: offer to turn one on, once.
                        if (tab.id == activeTabId && !host.autofillHint &&
                            !OasisAutofill.hintAlreadyShown(context) && !OasisAutofill.serviceEnabled(context)
                        ) {
                            view?.evaluateJavascript(HAS_PASSWORD_FIELD_JS) { r ->
                                if (r == "true" && !host.autofillHint && !OasisAutofill.hintAlreadyShown(context)) {
                                    OasisAutofill.markHintShown(context)
                                    host.autofillHint = true
                                }
                            }
                        }
                        view?.evaluateJavascript("(function(){if(window.__oasisScrollHook)return;window.__oasisScrollHook=true;var t=0;window.addEventListener('scroll',function(){var n=Date.now();if(n-t>80){t=n;try{OasisScroll.s();}catch(e){}}},true);})();", null)
                        if (!scrollRestored && tab.scrollY > 0) {
                            val y = tab.scrollY
                            view?.scrollTo(0, y)
                            view?.postDelayed({ view.scrollTo(0, y) }, 100)
                            view?.postDelayed({ view.scrollTo(0, y) }, 300)
                        }
                        scrollRestored = true
                        url?.let {
                            tab.url = it
                            val title = view?.title ?: it
                            tab.title = title
                            if (tab.id == activeTabId) {
                                currentUrl = it
                                pageTitle = title
                                addressInputState = addressInputState.copy(text = it)
                            }
                            val recordable = !it.startsWith("about:") && !it.startsWith("data:") && !it.startsWith("blob:")
                            if (recordable && historyList.firstOrNull()?.url != it) {
                                historyList = (listOf(HistoryItem(it, title)) + historyList).take(500)
                            }
                        }
                        if (tab.id == activeTabId) {
                            isLoading = false
                            canGoBack = canGoBack()
                            canGoForward = canGoForward()
                        }
                        swipeRefreshLayoutsMap[tab.id]?.isRefreshing = false
                        saveTabsToPrefs()
                    }
                }

                webChromeClient = object : WebChromeClient() {
                    override fun onCreateWindow(view: WebView?, isDialog: Boolean, isUserGesture: Boolean, resultMsg: android.os.Message?): Boolean {
                        // A window the page opens by itself, without any tap, is an ad or a trap.
                        if (!isUserGesture && OasisSearch.blockPopups(context)) {
                            view?.post { Toast.makeText(context, "Pop-up blocked", Toast.LENGTH_SHORT).show() }
                            return false
                        }
                        val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
                        // The pop-up gets a real, fully configured WebView in its own tab and is handed to the
                        // engine as the window.open target, so window.opener, postMessage and window.close()
                        // keep working between it and the tab that opened it (OAuth / "Sign in with ..." flows).
                        val popupWebView = WebView(context)
                        val popupTab = BrowserTab(url = "about:blank", title = "Web")
                        popupOpeners[popupTab.id] = tab.id
                        tabsList = tabsList + popupTab
                        getOrCreateWebView(popupTab, popupWebView)
                        activeTabId = popupTab.id
                        currentUrl = ""
                        addressInputState = TextFieldValue("")
                        transport.webView = popupWebView
                        resultMsg.sendToTarget()
                        return true
                    }

                    // <input type="file">: without this, upload buttons do nothing at all.
                    override fun onShowFileChooser(
                        webView: WebView?, filePathCallback: android.webkit.ValueCallback<Array<android.net.Uri>>?,
                        fileChooserParams: FileChooserParams?
                    ): Boolean {
                        host.fileCallback?.onReceiveValue(null)
                        host.fileCallback = filePathCallback
                        return try {
                            host.launchChooser(fileChooserParams!!.createIntent())
                            true
                        } catch (e: Exception) {
                            host.fileCallback = null
                            filePathCallback?.onReceiveValue(null)
                            false
                        }
                    }

                    // Camera and microphone for video calls, voice input and QR scanners.
                    override fun onPermissionRequest(request: android.webkit.PermissionRequest?) {
                        request ?: return
                        val resources = request.resources.toList()
                        val capture = resources.filter {
                            it == android.webkit.PermissionRequest.RESOURCE_VIDEO_CAPTURE || it == android.webkit.PermissionRequest.RESOURCE_AUDIO_CAPTURE
                        }
                        val protectedMedia = resources.filter { it == android.webkit.PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID }
                        if (capture.isEmpty()) {
                            if (protectedMedia.isNotEmpty()) request.grant(protectedMedia.toTypedArray()) else request.deny()
                            return
                        }
                        val wantsCamera = android.webkit.PermissionRequest.RESOURCE_VIDEO_CAPTURE in capture
                        val wantsMic = android.webkit.PermissionRequest.RESOURCE_AUDIO_CAPTURE in capture
                        val what = when {
                            wantsCamera && wantsMic -> "your camera and microphone"
                            wantsCamera -> "your camera"
                            else -> "your microphone"
                        }
                        val origin = request.origin?.host ?: "This site"
                        fun grant() {
                            val androidPerms = buildList {
                                if (wantsCamera) add(android.Manifest.permission.CAMERA)
                                if (wantsMic) add(android.Manifest.permission.RECORD_AUDIO)
                            }
                            withRuntimePermissions(androidPerms) {
                                // The page may have left while the Android dialog was open: answering then throws.
                                try {
                                    if (androidPerms.all { hasPermission(it) }) request.grant((capture + protectedMedia).toTypedArray())
                                    else request.deny()
                                } catch (_: Exception) { }
                            }
                        }
                        if ("$origin|$what" in host.siteGrants) { grant(); return }
                        if (tab.id != activeTabId || host.siteRequest != null) { request.deny(); return }
                        host.siteRequest = OasisHost.SiteRequest(origin, what, allow = { grant() }, deny = { try { request.deny() } catch (_: Exception) { } })
                    }

                    override fun onPermissionRequestCanceled(request: android.webkit.PermissionRequest?) {
                        host.siteRequest = null
                    }

                    override fun onGeolocationPermissionsShowPrompt(origin: String?, callback: android.webkit.GeolocationPermissions.Callback?) {
                        if (origin == null || callback == null) return
                        val name = android.net.Uri.parse(origin).host ?: origin
                        fun grant() {
                            val perms = listOf(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION)
                            withRuntimePermissions(perms) { try { callback.invoke(origin, perms.any { hasPermission(it) }, false) } catch (_: Exception) { } }
                        }
                        if ("$name|your location" in host.siteGrants) { grant(); return }
                        if (tab.id != activeTabId || host.siteRequest != null) { callback.invoke(origin, false, false); return }
                        host.siteRequest = OasisHost.SiteRequest(name, "your location", allow = { grant() }, deny = { callback.invoke(origin, false, false) })
                    }

                    override fun onGeolocationPermissionsHidePrompt() { host.siteRequest = null }

                    // Fullscreen video: the player's own fullscreen button.
                    override fun onShowCustomView(view: android.view.View?, callback: CustomViewCallback?) {
                        if (view == null) { callback?.onCustomViewHidden(); return }
                        if (host.customView != null) host.exitFullscreen()
                        host.customViewCallback = callback
                        host.customView = view
                    }

                    override fun onHideCustomView() { host.exitFullscreen() }

                    // alert() / confirm() / prompt(): silently ignored before, which broke many pages and forms.
                    private fun askJs(kind: OasisHost.JsKind, url: String?, message: String?, default: String?, ok: (String?) -> Unit, cancel: () -> Unit): Boolean {
                        if (tab.id != activeTabId || host.jsDialog != null) { cancel(); return true }
                        host.jsDialog = OasisHost.JsDialogRequest(
                            kind, android.net.Uri.parse(url ?: "").host.orEmpty(), message.orEmpty(), default, ok, cancel
                        )
                        return true
                    }

                    override fun onJsAlert(view: WebView?, url: String?, message: String?, result: android.webkit.JsResult?): Boolean =
                        askJs(OasisHost.JsKind.ALERT, url, message, null, { result?.confirm() }, { result?.cancel() })

                    override fun onJsConfirm(view: WebView?, url: String?, message: String?, result: android.webkit.JsResult?): Boolean =
                        askJs(OasisHost.JsKind.CONFIRM, url, message, null, { result?.confirm() }, { result?.cancel() })

                    override fun onJsPrompt(view: WebView?, url: String?, message: String?, defaultValue: String?, result: android.webkit.JsPromptResult?): Boolean =
                        askJs(OasisHost.JsKind.PROMPT, url, message, defaultValue, { result?.confirm(it ?: "") }, { result?.cancel() })

                    // window.close() from a pop-up: close its tab and go back to the tab that opened it.
                    override fun onCloseWindow(window: WebView?) {
                        windowCloser.value(tab.id)
                    }

                    override fun onProgressChanged(view: WebView?, newProgress: Int) {
                        super.onProgressChanged(view, newProgress)
                        if (tab.id == activeTabId) {
                            progress = newProgress / 100f
                            isLoading = newProgress < 100
                        }
                        if (newProgress >= 100) {
                            swipeRefreshLayoutsMap[tab.id]?.isRefreshing = false
                        }
                    }

                    override fun onReceivedTitle(view: WebView?, title: String?) {
                        super.onReceivedTitle(view, title)
                        title?.let {
                            tab.title = it
                            if (tab.id == activeTabId) {
                                pageTitle = it
                            }
                        }
                    }
                }

                setDownloadListener { url, userAgent, contentDisposition, rawMimeType, contentLength ->
                    val mimeType: String = rawMimeType.orEmpty()
                    // Links the page built itself have no address to fetch: read them from the page.
                    if (url.startsWith("data:")) {
                        decodeDataUrl(url)?.let { (bytes, mime) -> saveLocalDownload(bytes, mimeType.ifBlank { mime }, null) }
                        return@setDownloadListener
                    }
                    if (url.startsWith("blob:")) {
                        // A name only when the page gave one (download="..."), not a guess from a blob address.
                        val named = contentDisposition?.takeIf { it.contains("filename", ignoreCase = true) }
                            ?.let { android.webkit.URLUtil.guessFileName(url, it, mimeType.ifBlank { null }) }
                        val token = startBlobSession(named, null)
                        evaluateJavascript(blobReadJs(url, token, mimeType), null)
                        return@setDownloadListener
                    }
                    if (!(url.startsWith("http://") || url.startsWith("https://"))) {
                        Toast.makeText(context, "This kind of download isn\u2019t supported", Toast.LENGTH_SHORT).show()
                        return@setDownloadListener
                    }
                    val pageUrl = this@apply.url
                    // Some sites (Telegram Web) serve downloads through a service worker: the address only exists inside
                    // the page, so fetching it from outside gets a redirect with no target or an error. Those downloads
                    // are read by the page itself, the same way blob: links are.
                    val pageHost = try { java.net.URI(pageUrl ?: "").host } catch (_: Exception) { null }
                    val urlHost = try { java.net.URI(url).host } catch (_: Exception) { null }
                    val servedByPage = pageHost != null && urlHost != null && pageHost.equals(urlHost, ignoreCase = true)
                    fun handOverToPage() {
                        val named = contentDisposition?.takeIf { it.contains("filename", ignoreCase = true) }
                            ?.let { android.webkit.URLUtil.guessFileName(url, it, mimeType.ifBlank { null }) }
                        val token = startBlobSession(named, null)
                        evaluateJavascript(blobReadJs(url, token, mimeType), null)
                    }
                    if (servedByPage && urlHost!!.lowercase().let { it == "telegram.org" || it.endsWith(".telegram.org") }) {
                        handOverToPage()
                        return@setDownloadListener
                    }
                    class PageOnly(message: String) : java.io.IOException(message)
                    fun isModel(n: String): Boolean {
                        val l = n.lowercase()
                        return l.endsWith(".task") || l.endsWith(".bin") || l.endsWith(".gguf") || l.endsWith(".litertlm")
                    }
                    fun dirFor(n: String): File = writableDir(
                        if (isModel(n)) {
                            File(android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS), "Mu Cephei/Models")
                        } else {
                            File(customDownloadDir)
                        }
                    )

                    var fileName = sanitizeFileName(resolveBestFileName(url, contentDisposition, null, null, mimeType))
                    val destFile = uniqueDestination(dirFor(fileName), fileName)
                    fileName = destFile.name

                    val downloadItem = BrowserDownloadItem(
                        url = url,
                        fileName = fileName,
                        mimeType = mimeType,
                        destinationPath = destFile.absolutePath
                    )
                    downloadsList = listOf(downloadItem) + downloadsList

                    val shouldAutoShow = when (autoShowDownloadsMode) {
                        "ALWAYS" -> true
                        "MIN_SIZE" -> contentLength > 5 * 1024 * 1024L
                        "NEVER" -> false
                        else -> true
                    }
                    if (shouldAutoShow) showDownloadsDialog = true

                    val job = scope.launch(Dispatchers.IO) {
                        var partFileRef: File? = null
                        var connection: java.net.HttpURLConnection? = null
                        try {
                            // Redirects are followed by hand: the page's cookies and referrer belong to the site that
                            // asked for the download, so each hop gets only the cookies of its own address.
                            var current = url
                            var hops = 0
                            while (true) {
                                val c = URL(current).openConnection() as java.net.HttpURLConnection
                                connection = c
                                if (!userAgent.isNullOrBlank()) c.setRequestProperty("User-Agent", userAgent)
                                c.instanceFollowRedirects = false
                                c.connectTimeout = 20_000
                                c.readTimeout = 30_000
                                CookieManager.getInstance().getCookie(current)?.let { c.setRequestProperty("Cookie", it) }
                                if (!pageUrl.isNullOrBlank() && hops == 0) c.setRequestProperty("Referer", pageUrl)
                                c.connect()
                                val code = c.responseCode
                                if (code in 300..399) {
                                    val next = c.getHeaderField("Location")
                                        ?: throw (if (servedByPage) PageOnly("Redirect without a target") else java.io.IOException("Redirect without a target"))
                                    if (++hops > 8) throw java.io.IOException("Too many redirects")
                                    current = URL(URL(current), next).toString()
                                    c.disconnect()
                                    if (!(current.startsWith("http://") || current.startsWith("https://"))) throw java.io.IOException("Unsupported redirect")
                                    continue
                                }
                                if (code !in 200..299) {
                                    throw if (servedByPage && code in listOf(401, 403, 404, 405)) PageOnly("Server answered $code")
                                    else java.io.IOException("Server answered $code")
                                }
                                break
                            }
                            val conn = connection ?: throw java.io.IOException("No connection")

                            val headerCd = conn.getHeaderField("Content-Disposition")
                            val refined = sanitizeFileName(resolveBestFileName(url, contentDisposition, headerCd, conn.url.toString(), mimeType))

                            var targetFile = destFile
                            if (refined != destFile.name && !destFile.name.startsWith(refined.substringBeforeLast('.'))) {
                                targetFile = uniqueDestination(dirFor(refined), refined)
                                updateDownload(downloadItem.id) { it.copy(fileName = targetFile.name, destinationPath = targetFile.absolutePath) }
                            }

                            val totalSize = if (contentLength > 0) contentLength else conn.contentLengthLong
                            if (autoShowDownloadsMode == "MIN_SIZE" && totalSize > 5 * 1024 * 1024L) {
                                withContext(Dispatchers.Main) { showDownloadsDialog = true }
                            }
                            // Free space is checked up front, so a full phone fails at once instead of at 99%.
                            val free = (targetFile.parentFile ?: File(customDownloadDir)).usableSpace
                            if (totalSize > 0 && free in 1 until totalSize + 8L * 1024 * 1024) throw java.io.IOException("Not enough free space")

                            // Written under a temporary name and renamed when complete: a stopped download never
                            // leaves a half-written file with the real name.
                            val partFile = File(targetFile.parentFile, targetFile.name + ".part")
                            partFileRef = partFile
                            conn.inputStream.use { input ->
                                FileOutputStream(partFile).use { output ->
                                    val buffer = ByteArray(64 * 1024)
                                    var totalRead = 0L
                                    var lastPct = -1
                                    while (true) {
                                        ensureActive()
                                        val n = input.read(buffer)
                                        if (n == -1) break
                                        output.write(buffer, 0, n)
                                        totalRead += n
                                        if (totalSize > 0) {
                                            val pct = ((totalRead * 100) / totalSize).coerceIn(0, 99).toInt()
                                            if (pct != lastPct) {
                                                lastPct = pct
                                                updateDownload(downloadItem.id) { it.copy(progress = pct) }
                                            }
                                        }
                                    }
                                }
                            }
                            // Someone may have created the same name while this was downloading.
                            if (targetFile.exists()) targetFile = uniqueDestination(targetFile.parentFile ?: File(customDownloadDir), targetFile.name)
                            if (!partFile.renameTo(targetFile)) { partFile.copyTo(targetFile, overwrite = false); partFile.delete() }
                            val doneFile = targetFile
                            updateDownload(downloadItem.id) { it.copy(isComplete = true, progress = 100, fileName = doneFile.name, destinationPath = doneFile.absolutePath) }
                            withContext(Dispatchers.Main) {
                                Toast.makeText(context, "Downloaded: ${doneFile.name}", Toast.LENGTH_LONG).show()
                            }
                        } catch (e: kotlinx.coroutines.CancellationException) {
                            // Cancelled by the user (or Oasis closed): nothing half-written stays behind.
                            partFileRef?.delete()
                            throw e
                        } catch (e: Exception) {
                            partFileRef?.delete()
                            if (e is PageOnly) {
                                // Try again from inside the page, where the site's own code can answer the request.
                                withContext(Dispatchers.Main) {
                                    downloadsList = downloadsList.filter { it.id != downloadItem.id }
                                    handOverToPage()
                                }
                            } else {
                                updateDownload(downloadItem.id) { it.copy(isFailed = true) }
                                withContext(Dispatchers.Main) {
                                    Toast.makeText(context, "Download failed: ${e.localizedMessage ?: "network error"}", Toast.LENGTH_LONG).show()
                                }
                            }
                        } finally {
                            try { connection?.disconnect() } catch (_: Exception) { }
                        }
                    }
                    downloadJobs[downloadItem.id] = job
                    job.invokeOnCompletion { mainHandler.post { downloadJobs.remove(downloadItem.id) } }
                }

                // A pop-up WebView is loaded by the engine itself through the window.open transport.
                if (prebuilt == null && tab.url.isNotBlank()) {
                    loadUrl(tab.url)
                }
            }
        }
    }

    fun getOrCreateSwipeRefreshLayout(tab: BrowserTab): androidx.swiperefreshlayout.widget.SwipeRefreshLayout {
        return swipeRefreshLayoutsMap.getOrPut(tab.id) {
            val wv = getOrCreateWebView(tab)
            androidx.swiperefreshlayout.widget.SwipeRefreshLayout(context).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                setColorSchemeColors(primaryColorArgb)
                setProgressBackgroundColorSchemeColor(surfaceColorArgb)
                setOnRefreshListener {
                    wv.reload()
                }
                // A deliberate pull is still needed, but a shorter one than before. The layout counts only half of the
                // finger's travel, so 200dp meant dragging about 400dp (6 cm); 120dp is about 240dp (3.8 cm), still
                // twice Android's default. Never while the finger is scrolling inside an element of the page.
                setDistanceToTriggerSync((120 * resources.displayMetrics.density).toInt())
                // Refresh only for a pull that (1) starts in the upper half of the screen, (2) starts on the
                // page itself rather than inside a scrolling panel, frame or video, (3) comes while nothing
                // on the page has scrolled in the last moment, and (4) is not the tail of a scroll: the page
                // has not scrolled at all since the finger went down (a long scroll up that reaches the top and
                // keeps going is not a refresh).
                setOnChildScrollUpCallback { _, _ ->
                    val startedLow = (touchStartY[tab.id] ?: 0f) > wv.height * 0.5f
                    val recentlyScrolled = android.os.SystemClock.uptimeMillis() - (lastScrollMs[tab.id] ?: 0L) < 900L
                    wv.scrollY > 0 || innerScrollMap[tab.id] == true || startedLow || recentlyScrolled ||
                        scrolledThisGesture[tab.id] == true
                }
                (wv.parent as? ViewGroup)?.removeView(wv)
                addView(
                    wv,
                    ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                )
            }
        }
    }

    /** Loads [url] in [tab]. A WebView that is created here already loads the tab's address, so it is not told twice. */
    fun loadInTab(tab: BrowserTab, url: String) {
        val existed = webViewsMap.containsKey(tab.id)
        tab.url = url
        if (tab.id == activeTabId) {
            currentUrl = url
            addressInputState = TextFieldValue(text = url, selection = TextRange.Zero)
        }
        val wv = getOrCreateWebView(tab)
        if (existed) wv.loadUrl(url)
    }

    fun navigateTo(input: String) {
        val url = toNavigableUrl(input) { OasisSearch.urlFor(context, it) } ?: return
        loadInTab(activeTab, url)
    }
    oasisSearchHook.value = { navigateTo(it) }

    val evaluateLiveText: ((String) -> Unit) -> Unit = { callback ->
        val wv = webViewsMap[activeTabId]
        if (wv != null) {
            wv.evaluateJavascript(extractTextJs) { result: String? ->
                val clean = parseJsString(gson, result)
                val finalText = if (clean.isNotBlank()) clean else selectedText.ifBlank { pageTitle }
                callback(finalText)
            }
        } else {
            callback(selectedText.ifBlank { pageTitle })
        }
    }

    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val keyboardController = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    fun dropAddressFocus() {
        focusManager.clearFocus(force = true)
        keyboardController?.hide()
    }
    // Touching the page while the address bar is being edited collapses it again.
    webTouchHandler.value = { if (addressBarFocused.value) dropAddressFocus() }

    // Links sent from Capsule, Haven, notes or other apps: open in the current tab if it is an empty
    // Speed Dial, otherwise in a fresh tab, and load straight away.
    LaunchedEffect(openRequest?.nonce) {
        val req = openRequest ?: return@LaunchedEffect
        if (req.url.isBlank()) return@LaunchedEffect
        dropAddressFocus()
        val url = if (req.url.startsWith("http://") || req.url.startsWith("https://")) req.url else "https://${req.url}"
        val target = if (activeTab.url.isBlank()) activeTab else BrowserTab(url = "", title = "Web").also {
            tabsList = tabsList + it
            activeTabId = it.id
        }
        target.title = "Web"
        loadInTab(target, url)
    }

    LaunchedEffect(initialWebUrl) {
        initialWebUrl?.let { url ->
            // Only update if no active WebView exists, preserving state for lazy loading
            val wv = webViewsMap[activeTabId]
            if (wv == null && url != activeTab.url) {
                activeTab.url = url
                activeTab.title = "Web"
                currentUrl = url
                addressInputState = TextFieldValue(text = url, selection = TextRange.Zero)
            }
        }
    }

    // Oasis stays alive while you're on Capsule/Haven, but its pages are paused (no JS timers,
    // animations or background work) so the other screens stay smooth. Scroll position and tabs
    // are untouched and resume instantly on return.
    LaunchedEffect(pagerState.targetPage, activeTabId, renderGeneration, popupOpeners.size) {
        val oasisVisible = pagerState.targetPage == 2
        lastUsed[activeTabId] = System.currentTimeMillis()
        // Only the tab on screen runs. Background tabs stay paused, so a heavy page left in another tab
        // no longer keeps burning CPU, GPU and memory behind the one you are using.
        webViewsMap.forEach { (id, wv) ->
            if (oasisVisible && (id == activeTabId || id in popupOpeners.values)) {
                wv.onResume()
                wv.invalidate()
            } else {
                wv.onPause()
            }
        }
    }

    // System back button handling
    // Only while Oasis is the page on screen: it stays composed behind Capsule and Haven, and an
    // always-on handler there would swallow Back (selection mode, leaving the app) on those pages.
    BackHandler(enabled = pagerState.targetPage == 2) {
        scope.launch {
            val wv = webViewsMap[activeTabId]
            if (wv != null && wv.canGoBack()) {
                wv.goBack()
            } else if (activeTabId in popupOpeners.keys) {
                // A pop-up (login / authorize window) with nothing to go back to: close it and return to the tab
                // that opened it, instead of leaving Oasis.
                windowCloser.value(activeTabId)
            } else if (com.mucephei.app.util.AppSession.exitOnOasisBack) {
                // Opened by a link from another app: no more pages here, so go back to what the person was doing.
                var c: android.content.Context = context
                while (c is android.content.ContextWrapper && c !is android.app.Activity) c = c.baseContext
                (c as? android.app.Activity)?.finish()
            } else if (pagerState.currentPage > 0) {
                pagerState.animateScrollToPage(pagerState.currentPage - 1)
            }
        }
    }

    // Dialogs
    if (showAiActionsDialog) {
        AiActionsDialog(
            selectedText = selectedText,
            onDismiss = { showAiActionsDialog = false },
            onSaveAsNote = {
                showAiActionsDialog = false
                scope.launch(Dispatchers.IO) {
                    val note = Note(title = pageTitle, bodyText = selectedText)
                    repository.saveNote(note)
                    withContext(Dispatchers.Main) {
                        Toast.makeText(context, "Saved as note to Capsule", Toast.LENGTH_SHORT).show()
                    }
                }
            },
            onSendToHaven = {
                showAiActionsDialog = false
                onNavigateToHaven(HavenRequest.TextPrompt(selectedText))
            },
            onSummarize = {
                showAiActionsDialog = false
                onNavigateToHaven(HavenRequest.Summarize(content = selectedText, title = pageTitle))
            },
            onDefine = {
                showAiActionsDialog = false
                onNavigateToHaven(HavenRequest.Define(term = selectedText))
            },
            onExplain = {
                showAiActionsDialog = false
                onNavigateToHaven(HavenRequest.Explain(content = selectedText))
            }
        )
    }

    // The floating Notes / Haven panels. The last entry is the one on screen; earlier ones are minimized and
    // come back when the one in front is closed. Tapping a toolbar button shows its panel, tapping it again
    // minimizes it; opening the other one tucks the first behind it.
    var panelStack by remember { mutableStateOf<List<String>>(emptyList()) }
    var notesEditingId by remember { mutableStateOf<String?>(null) }
    fun togglePanel(kind: String) {
        panelStack = if (panelStack.lastOrNull() == kind) panelStack.dropLast(1)
        else panelStack.filter { it != kind } + kind
    }
    fun closeTopPanel() {
        panelStack = panelStack.dropLast(1)
    }

    newTabOpener.value = { url ->
        val t = BrowserTab(url = url, title = "Web")
        tabsList = tabsList + t
        activeTabId = t.id
        currentUrl = url
        addressInputState = TextFieldValue(text = url, selection = TextRange.Zero)
    }

    fun openNewTab() {
        val newTab = BrowserTab(url = "", title = "Speed Dial")
        tabsList = tabsList + newTab
        activeTabId = newTab.id
        currentUrl = ""
        addressInputState = TextFieldValue("")
    }
    fun selectTab(tab: BrowserTab) {
        dropAddressFocus()
        activeTabId = tab.id
        currentUrl = tab.url
        addressInputState = TextFieldValue(text = tab.url, selection = TextRange.Zero)
        pageTitle = tab.title
    }
    fun closeTab(tab: BrowserTab) {
        if (tab.url.isNotBlank() && tab.url != "about:blank") {
            closedTabs.add(0, tab.url to tab.title)
            while (closedTabs.size > 10) closedTabs.removeAt(closedTabs.lastIndex)
        }
        host.findOpen = false
        if (host.customView != null) host.exitFullscreen()
        val openerId = popupOpeners.remove(tab.id)
        popupOpeners.entries.removeAll { it.value == tab.id }
        if (activeTabId == tab.id) {
            // Whatever this page was still waiting for is answered, so its script is never left hanging.
            host.jsDialog?.cancel?.invoke(); host.jsDialog = null
            host.siteRequest?.deny?.invoke(); host.siteRequest = null
            host.auth?.handler?.cancel(); host.auth = null
        }
        forgetTab(tab.id)
        if (tabsList.size <= 1) {
            // Closing the last tab leaves a fresh Speed Dial tab instead of refusing.
            swipeRefreshLayoutsMap.remove(tab.id)?.removeAllViews()
            webViewsMap.remove(tab.id)?.let { destroyWebView(it) }
            val blank = BrowserTab(url = "", title = "Speed Dial")
            tabsList = listOf(blank)
            activeTabId = blank.id
            currentUrl = ""
            addressInputState = TextFieldValue("")
            pageTitle = ""
            return
        }
        swipeRefreshLayoutsMap.remove(tab.id)?.removeAllViews()
        webViewsMap.remove(tab.id)?.let { destroyWebView(it) }
        val newTabs = tabsList.filter { it.id != tab.id }
        tabsList = newTabs
        if (activeTabId == tab.id) {
            val next = newTabs.find { it.id == openerId } ?: newTabs.first()
            activeTabId = next.id
            currentUrl = next.url
            addressInputState = TextFieldValue(text = currentUrl, selection = TextRange.Zero)
            pageTitle = next.title
        }
    }
    windowCloser.value = { id ->
        // Posted: the WebView must not be destroyed from inside its own onCloseWindow callback.
        android.os.Handler(android.os.Looper.getMainLooper()).post {
            tabsList.find { it.id == id }?.let { closeTab(it) }
        }
    }

    if (showTabsDialog) {
        TabsSwitcherDialog(
            tabsList = tabsList,
            activeTabId = activeTabId,
            onDismiss = { showTabsDialog = false },
            onNewTab = {
                openNewTab()
                showTabsDialog = false
            },
            onSelectTab = { tab ->
                selectTab(tab)
                showTabsDialog = false
            },
            onCloseTab = { tab -> closeTab(tab) }
        )
    }

    if (showClearDataDialog) {
        ClearBrowsingDataDialog(
            onDismiss = { showClearDataDialog = false },
            onConfirmClear = { clearHistory, clearCookiesCache, clearPasswords, clearDownloads ->
                showClearDataDialog = false
                if (clearHistory) {
                    closedTabs.clear()
                    historyList = emptyList()
                    prefs.edit().remove("history_json").apply()
                }
                if (clearCookiesCache) {
                    swipeRefreshLayoutsMap.values.forEach { it.isRefreshing = false }
                    webViewsMap.values.forEach { it.clearCache(true) }
                    CookieManager.getInstance().removeAllCookies(null)
                    WebStorage.getInstance().deleteAllData()
                    CookieManager.getInstance().flush()
                }
                if (clearPasswords) {
                    WebViewDatabase.getInstance(context).clearHttpAuthUsernamePassword()
                }
                if (clearDownloads) {
                    downloadsList = emptyList()
                }
                Toast.makeText(context, "Selected browsing data cleared", Toast.LENGTH_SHORT).show()
            }
        )
    }

    if (showHistoryDialog) {
        HistoryDialog(
            historyList = historyList,
            onDismiss = { showHistoryDialog = false },
            onItemClick = { item ->
                showHistoryDialog = false
                loadInTab(activeTab, item.url)
            },
            onDeleteItem = { item -> historyList = historyList.filter { it != item } }
        )
    }

    if (showBookmarksDialog) {
        BookmarksDialog(
            bookmarksList = bookmarksList,
            onDismiss = { showBookmarksDialog = false },
            onItemClick = { item ->
                showBookmarksDialog = false
                loadInTab(activeTab, item.url)
            },
            onDeleteItem = { item -> bookmarksList = bookmarksList.filter { it != item } }
        )
    }

    if (showDownloadsDialog) {
        DownloadManagerDialog(
            downloadsList = downloadsList,
            onDismiss = { showDownloadsDialog = false },
            onWallpaperSet = { destinationPath ->
                val file = File(destinationPath)
                if (file.exists() && com.mucephei.app.util.isWallpaperImage(destinationPath)) {
                    onWallpaperChanged(destinationPath, 0f)
                    Toast.makeText(context, "Set as app wallpaper", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(context, "Saved at $destinationPath", Toast.LENGTH_LONG).show()
                }
            },
            onOpen = { item -> com.mucephei.app.util.openDownloadedFile(context, item.destinationPath, item.mimeType) },
            onShare = { item -> com.mucephei.app.util.shareDownloadedFile(context, item.destinationPath, item.mimeType) },
            onDelete = { item ->
                downloadJobs.remove(item.id)?.cancel()
                if (item.destinationPath.isNotBlank()) {
                    File(item.destinationPath).delete()
                    File(item.destinationPath + ".part").delete()
                }
                downloadsList = downloadsList.filterNot { it.id == item.id }
                Toast.makeText(context, "Deleted ${item.fileName}", Toast.LENGTH_SHORT).show()
            }
        )
    }

    if (showSettingsDialog) {
        BrowserSettingsDialog(
            customDownloadDir = customDownloadDir,
            onDownloadDirChange = {
                customDownloadDir = it
                prefs.edit().putString("download_dir", it).apply()
            },
            customExtensionsStr = customExtensionsStr,
            onExtensionsChange = {
                customExtensionsStr = it
                prefs.edit().putString("custom_extensions", it).apply()
            },
            autoShowDownloadsMode = autoShowDownloadsMode,
            onAutoShowModeChange = { mode ->
                autoShowDownloadsMode = mode
                prefs.edit().putString("auto_show_downloads", mode).apply()
            },
            onOpenClearData = {
                showSettingsDialog = false
                showClearDataDialog = true
            },
            disabledForever = toolbarDisabledForever,
            onDisabledForeverChange = {
                toolbarDisabledForever = it
                prefs.edit().putBoolean("toolbar_disabled_forever", it).apply()
            },
            orientation = toolbarOrientation,
            onOrientationChange = {
                toolbarOrientation = it
                prefs.edit().putString("toolbar_orientation", it).apply()
            },
            transparency = toolbarTransparency,
            onTransparencyChange = {
                toolbarTransparency = it
                prefs.edit().putFloat("toolbar_transparency", it).apply()
            },
            sizePreset = toolbarSize,
            onSizePresetChange = {
                toolbarSize = it
                prefs.edit().putString("toolbar_size", it).apply()
            },
            autoPopup = toolbarAutoPopup,
            onAutoPopupChange = {
                toolbarAutoPopup = it
                prefs.edit().putBoolean("toolbar_auto_popup", it).apply()
            },
            suppressOnPageLoad = toolbarSuppressOnPageLoad,
            onSuppressOnPageLoadChange = {
                toolbarSuppressOnPageLoad = it
                prefs.edit().putBoolean("toolbar_suppress_on_page_load", it).apply()
            },
            functionOrderStr = withAskAiFirst(toolbarFunctionOrderStr),
            onFunctionOrderChange = {
                toolbarFunctionOrderStr = it
                prefs.edit().putString("toolbar_function_order", it).apply()
            },
            disabledFunctionsStr = toolbarDisabledFunctionsStr,
            onDisabledFunctionsChange = {
                toolbarDisabledFunctionsStr = it
                prefs.edit().putString("toolbar_disabled_functions", it).apply()
            },
            showAskAiButton = showFloatingAskAi,
            onShowAskAiButtonChange = {
                showFloatingAskAi = it
                prefs.edit().putBoolean("show_floating_ask_ai", it).apply()
            },
            openExternalApps = openExternalApps,
            onOpenExternalAppsChange = {
                openExternalApps = it
                prefs.edit().putBoolean("open_external_apps", it).apply()
            },
            showPageActionsButton = showPageActionsFab,
            onShowPageActionsButtonChange = {
                showPageActionsFab = it
                prefs.edit().putBoolean("show_page_actions_fab", it).apply()
            },
            onDismiss = { showSettingsDialog = false }
        )
    }

    if (showAddSpeedDialDialog) {
        AddSpeedDialDialog(
            initialTitle = initialSpeedDialTitle,
            initialUrl = initialSpeedDialUrl,
            onDismiss = { showAddSpeedDialDialog = false },
            onConfirm = { title, url, subtitle ->
                showAddSpeedDialDialog = false
                val cleanUrl = toNavigableUrl(url) { it } ?: return@AddSpeedDialDialog
                val hostSubtitle = try {
                    android.net.Uri.parse(cleanUrl).host ?: cleanUrl
                } catch (_: Exception) {
                    cleanUrl
                }
                val newItem = SpeedDialItem(
                    title = title.ifBlank { cleanUrl },
                    url = cleanUrl,
                    subtitle = subtitle.ifBlank { hostSubtitle }
                )
                if (speedDialList.none { it.url == cleanUrl }) {
                    speedDialList = speedDialList + newItem
                    Toast.makeText(context, "Added to Speed Dial", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(context, "Speed dial entry already exists", Toast.LENGTH_SHORT).show()
                }
            }
        )
    }

    // The status bar is hidden app-wide (see MainActivity), so the page already runs full screen here.
    val onOasisPage = pagerState.currentPage == 2

    // Never leave the address bar focused behind the user's back (returning from another app,
    // opening a link, switching pages): that pops the keyboard and the history suggestions.
    DisposableEffect(context) {
        val lifecycle = (context.findActivity() as? androidx.lifecycle.LifecycleOwner)?.lifecycle
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) dropAddressFocus()
            if (event == androidx.lifecycle.Lifecycle.Event.ON_PAUSE) {
                // Cookies and tabs are written out now: the process can be killed in the background without notice.
                CookieManager.getInstance().flush()
                saveTabsToPrefs()
            }
        }
        lifecycle?.addObserver(observer)
        onDispose { lifecycle?.removeObserver(observer) }
    }

    // When Android runs short of memory, give back the pages nobody is looking at (they reload when selected).
    DisposableEffect(context) {
        val callbacks = object : android.content.ComponentCallbacks2 {
            override fun onTrimMemory(level: Int) {
                if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) evictOldWebViews(activeTabId, maxLive = 3)
            }
            override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {}
            @Deprecated("Replaced by onTrimMemory")
            override fun onLowMemory() { evictOldWebViews(activeTabId, maxLive = 3) }
        }
        context.registerComponentCallbacks(callbacks)
        onDispose { context.unregisterComponentCallbacks(callbacks) }
    }

    // ---- Find in page ----
    fun openFind() {
        val wv = webViewsMap[activeTabId] ?: return
        wv.setFindListener { active, total, _ -> host.findIndex = active; host.findTotal = total }
        host.findOpen = true
    }
    fun closeFind() {
        webViewsMap[activeTabId]?.clearMatches()
        host.findOpen = false
        host.findQuery = ""
        host.findIndex = 0
        host.findTotal = 0
    }
    fun updateFind(query: String) {
        host.findQuery = query
        val wv = webViewsMap[activeTabId] ?: return
        if (query.isEmpty()) { wv.clearMatches(); host.findIndex = 0; host.findTotal = 0 } else wv.findAllAsync(query)
    }
    LaunchedEffect(activeTabId) { if (host.findOpen) closeFind() }

    // ---- Page actions (the "more" menu) ----
    fun toggleDesktop() {
        val wv = webViewsMap[activeTabId] ?: return
        val on = activeTabId !in host.desktopTabs
        if (on) host.desktopTabs.add(activeTabId) else host.desktopTabs.remove(activeTabId)
        prefs.edit().putStringSet("desktop_tabs", host.desktopTabs.toSet()).apply()
        applyDesktopMode(wv, on)
        wv.reload()
        Toast.makeText(context, if (on) "Desktop site" else "Mobile site", Toast.LENGTH_SHORT).show()
    }
    fun sharePage() {
        val u = webViewsMap[activeTabId]?.url ?: activeTab.url
        if (u.isNotBlank()) shareText(context, if (pageTitle.isNotBlank()) "$pageTitle\n$u" else u)
    }
    fun copyPageLink() {
        val u = webViewsMap[activeTabId]?.url ?: activeTab.url
        if (u.isBlank()) return
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        cm.setPrimaryClip(android.content.ClipData.newPlainText("Link", u))
        Toast.makeText(context, "Link copied", Toast.LENGTH_SHORT).show()
    }
    fun openPageExternally() {
        val u = webViewsMap[activeTabId]?.url ?: activeTab.url
        if (u.isNotBlank()) openExternally(context, u)
    }
    fun printPage() {
        val wv = webViewsMap[activeTabId] ?: return
        try {
            val name = pageTitle.ifBlank { "Page" }
            val pm = context.getSystemService(Context.PRINT_SERVICE) as android.print.PrintManager
            pm.print(name, wv.createPrintDocumentAdapter(name), android.print.PrintAttributes.Builder().build())
        } catch (e: Exception) {
            Toast.makeText(context, "Can\u2019t print this page", Toast.LENGTH_SHORT).show()
        }
    }
    fun reopenClosedTab() {
        if (closedTabs.isEmpty()) return
        val (u, _) = closedTabs.removeAt(0)
        newTabOpener.value(u)
    }
    LaunchedEffect(onOasisPage) { if (!onOasisPage) dropAddressFocus() }

    Box(
        modifier = Modifier.fillMaxSize()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
        ) {
            if (isLoading) {
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp),
                    color = com.mucephei.app.ui.components.glassAccent(),
                    trackColor = Color.Transparent
                )
            }

            // WebView or Speed Dial Container
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    // Observe (never consume) the first touch of every gesture: tapping anywhere in the
                    // content area while the address bar is focused collapses it. The WebView itself is
                    // covered by its own touch listener.
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                if (addressBarFocused.value &&
                                    event.changes.any { it.pressed && !it.previousPressed }
                                ) dropAddressFocus()
                            }
                        }
                    }
            ) {
                if (activeTab.url.isBlank()) {
                    OasisSpeedDialView(
                        entries = speedDialList,
                        onEntryClick = { entry ->
                            activeTab.title = entry.title
                            loadInTab(activeTab, entry.url)
                        },
                        onAddEntryClick = {
                            initialSpeedDialTitle = ""
                            initialSpeedDialUrl = ""
                            showAddSpeedDialDialog = true
                        },
                        onDeleteEntryClick = { entryToDelete ->
                            speedDialList = speedDialList.filter { it != entryToDelete }
                            Toast.makeText(context, "Removed from Speed Dial", Toast.LENGTH_SHORT).show()
                        }
                    )
                } else {
                    key(activeTabId, renderGeneration) {
                        val srl = getOrCreateSwipeRefreshLayout(activeTab)
                        AndroidView(
                            factory = {
                                (srl.parent as? ViewGroup)?.removeView(srl)
                                srl
                            },
                            modifier = Modifier.fillMaxSize()
                        ) { _ -> }
                    }
                }

                if (host.findOpen) {
                    OasisFindBar(
                        host = host,
                        onQueryChange = { updateFind(it) },
                        onNext = { webViewsMap[activeTabId]?.findNext(true) },
                        onPrevious = { webViewsMap[activeTabId]?.findNext(false) },
                        onClose = { closeFind() },
                        modifier = Modifier.align(Alignment.TopCenter).zIndex(5f)
                    )
                }

                // Floating Text Selection Toolbar evaluating live JS text on click
                TextSelectionToolbar(
                    visible = selectedTextToolbarVisible,
                    selectedText = selectedText,
                    onDismiss = { selectedTextToolbarVisible = false; dismissedText = selectedText },
                    onAskAi = {
                        selectedTextToolbarVisible = false
                        openAskAi(selectedText)
                    },
                    onSummarizeWithHaven = {
                        selectedTextToolbarVisible = false
                        evaluateLiveText { text ->
                            onNavigateToHaven(HavenRequest.Summarize(text, pageTitle))
                        }
                    },
                    onAnalyzeWithHaven = {
                        selectedTextToolbarVisible = false
                        evaluateLiveText { text ->
                            onNavigateToHaven(HavenRequest.AnalyzeNote(title = pageTitle, bodyText = text))
                        }
                    },
                    onDefineWithHaven = {
                        selectedTextToolbarVisible = false
                        evaluateLiveText { text ->
                            onNavigateToHaven(HavenRequest.Define(text))
                        }
                    },
                    onAddToNewNote = {
                        selectedTextToolbarVisible = false
                        evaluateLiveText { text ->
                            scope.launch(Dispatchers.IO) {
                                val newNote = Note(title = pageTitle, bodyText = text)
                                repository.saveNote(newNote)
                                withContext(Dispatchers.Main) {
                                    Toast.makeText(context, "Added to new note in Capsule", Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                    },
                    onAppendToLastNote = {
                        selectedTextToolbarVisible = false
                        evaluateLiveText { text ->
                            scope.launch(Dispatchers.IO) {
                                // The open note, else the last opened one, else the latest edited (see NoteInbox).
                                val target = com.mucephei.app.util.NoteInbox.append(context, repository, text = text)
                                withContext(Dispatchers.Main) {
                                    if (target != null) {
                                        Toast.makeText(context, "Appended to '${target.title.ifBlank { "Note" }}'", Toast.LENGTH_SHORT).show()
                                    } else {
                                        scope.launch(Dispatchers.IO) { repository.saveNote(Note(title = pageTitle, bodyText = text)) }
                                        Toast.makeText(context, "Created new note in Capsule", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            }
                        }
                    },
                    onSearchWithOasis = {
                        selectedTextToolbarVisible = false
                        evaluateLiveText { text ->
                            navigateTo(text)
                        }
                    },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 12.dp),
                    disabledForever = toolbarDisabledForever,
                    orientation = toolbarOrientation,
                    transparency = toolbarTransparency,
                    sizePreset = toolbarSize,
                    functionOrder = withAskAiFirst(toolbarFunctionOrderStr).split(",").map { it.trim() }.filter { it.isNotBlank() },
                    disabledFunctions = toolbarDisabledFunctionsStr.split(",").map { it.trim() }.filter { it.isNotBlank() }.toSet(),
                    noAutoPopupAtAll = !toolbarAutoPopup
                )

                // Image Long-Click Floating Toolbar
                ImageSelectionToolbar(
                    visible = imageToolbarVisible,
                    imageUrl = selectedImageUrl,
                    onDismiss = { imageToolbarVisible = false; dismissedImageUrl = selectedImageUrl },
                    onSendToCapsule = {
                        imageToolbarVisible = false
                        val imgUrl = selectedImageUrl
                        scope.launch(Dispatchers.IO) {
                            val savedFile = saveWebImage(imgUrl, repository.mediaDirectory)
                            if (savedFile != null) {
                                val mediaItem = MediaItem(
                                    type = MediaItemType.PHOTO,
                                    uri = savedFile.absolutePath,
                                    metadata = MediaMetadata(
                                        title = savedFile.name,
                                        fileName = savedFile.name
                                    )
                                )
                                val newNote = Note(
                                    title = pageTitle,
                                    bodyText = "",
                                    media = listOf(mediaItem)
                                )
                                repository.saveNote(newNote)
                                withContext(Dispatchers.Main) {
                                    Toast.makeText(context, "Image sent to Capsule note", Toast.LENGTH_SHORT).show()
                                }
                            } else {
                                withContext(Dispatchers.Main) {
                                    Toast.makeText(context, "Failed to download image", Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                    },
                    onCopyImage = {
                        imageToolbarVisible = false
                        val imgUrl = selectedImageUrl
                        scope.launch(Dispatchers.IO) {
                            val tmp = File(context.cacheDir, "clip").apply { mkdirs() }
                            val savedFile = saveWebImage(imgUrl, tmp)
                            withContext(Dispatchers.Main) {
                                if (savedFile != null) {
                                    com.mucephei.app.ui.components.ImageClipboard.copy(context, savedFile.absolutePath)
                                    Toast.makeText(context, "Image copied. Paste it in a note's AI Actions > Images.", Toast.LENGTH_LONG).show()
                                } else {
                                    Toast.makeText(context, "Failed to copy image", Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                    },
                    onDownload = {
                        imageToolbarVisible = false
                        val imgUrl = selectedImageUrl
                        scope.launch(Dispatchers.IO) {
                            // Same place and same list as every other download (Downloads dialog, custom folder).
                            val dir = writableDir(File(customDownloadDir))
                            val saved = saveWebImage(imgUrl, dir)
                            withContext(Dispatchers.Main) {
                                if (saved != null) {
                                    val mime = android.webkit.MimeTypeMap.getSingleton()
                                        .getMimeTypeFromExtension(saved.extension.lowercase()) ?: "image/*"
                                    val item = BrowserDownloadItem(
                                        url = imgUrl.take(2000), fileName = saved.name, mimeType = mime,
                                        progress = 100, isComplete = true, destinationPath = saved.absolutePath
                                    )
                                    downloadsList = listOf(item) + downloadsList
                                    // Make it show up in the gallery as well.
                                    android.media.MediaScannerConnection.scanFile(context, arrayOf(saved.absolutePath), arrayOf(mime), null)
                                    Toast.makeText(context, "Image downloaded: ${saved.name}", Toast.LENGTH_LONG).show()
                                    if (autoShowDownloadsMode == "ALWAYS") showDownloadsDialog = true
                                } else {
                                    Toast.makeText(context, "Failed to download image", Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                    },
                    onAppendToNote = {
                        imageToolbarVisible = false
                        val imgUrl = selectedImageUrl
                        scope.launch(Dispatchers.IO) {
                            val savedFile = saveWebImage(imgUrl, repository.mediaDirectory)
                            if (savedFile == null) {
                                withContext(Dispatchers.Main) { Toast.makeText(context, "Failed to download image", Toast.LENGTH_SHORT).show() }
                                return@launch
                            }
                            val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                            android.graphics.BitmapFactory.decodeFile(savedFile.absolutePath, bounds)
                            val item = MediaItem(
                                type = MediaItemType.PHOTO,
                                uri = savedFile.absolutePath,
                                metadata = MediaMetadata(
                                    title = savedFile.name,
                                    fileName = savedFile.name,
                                    aspectRatio = if (bounds.outWidth > 0 && bounds.outHeight > 0) bounds.outWidth.toFloat() / bounds.outHeight else null
                                )
                            )
                            // Goes to the note that is open, else the last one that was opened.
                            val target = com.mucephei.app.util.NoteInbox.append(context, repository, media = listOf(item))
                            withContext(Dispatchers.Main) {
                                if (target != null) {
                                    Toast.makeText(context, "Image added to '${target.title.ifBlank { "Note" }}'", Toast.LENGTH_SHORT).show()
                                } else {
                                    // No notes yet: make one.
                                    scope.launch(Dispatchers.IO) { repository.saveNote(Note(title = pageTitle, bodyText = "", media = listOf(item))) }
                                    Toast.makeText(context, "Image sent to a new note", Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                    },
                    onSetAsWallpaper = {
                        imageToolbarVisible = false
                        val imgUrl = selectedImageUrl
                        scope.launch(Dispatchers.IO) {
                            val savedFile = saveWebImage(imgUrl, repository.mediaDirectory)
                            if (savedFile != null) {
                                withContext(Dispatchers.Main) {
                                    onWallpaperChanged(savedFile.absolutePath, 0f)
                                    Toast.makeText(context, "Image set as wallpaper", Toast.LENGTH_SHORT).show()
                                }
                            } else {
                                withContext(Dispatchers.Main) {
                                    Toast.makeText(context, "Failed to set wallpaper", Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                    },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 12.dp)
                )

                // Floating "Ask AI": same as "Ask AI about this page" in the menu. Only while a page is
                // open, and hidden while a selection toolbar is showing so the two never overlap.
                // Panels exist only while open: closed, they compose nothing at all.
                when (panelStack.lastOrNull()) {
                    "notes" -> OasisNotesPanel(
                        repository = repository,
                        editingId = notesEditingId,
                        onEditingIdChange = { notesEditingId = it },
                        onClose = { closeTopPanel() }
                    )
                    "haven" -> OasisHavenPanel(repository = repository, onClose = { closeTopPanel() })
                }

                // Ask AI sits bottom-left, like Capsule's AI buttons; the page-actions button owns the bottom-right.
                if (askAi != null && showFloatingAskAi && activeTab.url.isNotBlank() && !selectedTextToolbarVisible && !imageToolbarVisible) {
                    MovableFloating(
                        prefsKey = "oasis_ai_left",
                        alignment = Alignment.BottomStart,
                        basePadding = androidx.compose.foundation.layout.PaddingValues(start = 14.dp, bottom = 24.dp)
                    ) {
                        OasisAskAiButton(visible = true, onClick = { openAskAi(null) })
                    }
                }

                // Page actions: one tap unfolds Reload, Find in page, Back and Share above the button. Only while a
                // page is open, and out of the way of the selection toolbars and the Notes / Haven panels.
                if (showPageActionsFab && activeTab.url.isNotBlank() && !selectedTextToolbarVisible && !imageToolbarVisible && panelStack.isEmpty()) {
                    // Movable and tuckable like the Ask AI button; the spot is remembered.
                    MovableFloating(
                        prefsKey = "oasis_page_fab",
                        alignment = Alignment.BottomEnd,
                        basePadding = androidx.compose.foundation.layout.PaddingValues(end = 10.dp, bottom = 18.dp),
                        tabIcon = Icons.Rounded.Explore
                    ) {
                    OasisFabCluster(
                        isLoading = isLoading,
                        canGoBack = canGoBack,
                        onReload = {
                            val wv = webViewsMap[activeTabId]
                            if (wv != null) { if (isLoading) wv.stopLoading() else wv.reload() }
                        },
                        onFindInPage = { openFind() },
                        onBack = {
                            val wv = webViewsMap[activeTabId]
                            if (wv != null && wv.canGoBack()) wv.goBack()
                        },
                        onShare = { sharePage() }
                    )
                    }
                }
            }

            // The tab row and toolbar form one block; its height is where the floating panels stop, so the
            // toolbar buttons stay tappable (the same button closes the panel it opened).
            Column {
                // Open tabs: a row of chips right above the toolbar, in easy reach of the thumb.
                OasisTabStrip(
                    tabs = tabsList,
                    activeTabId = activeTabId,
                    onSelect = { selectTab(it) },
                    onClose = { closeTab(it) },
                    onNew = { openNewTab() }
                )

                // Browser Bottom Navigation Bar
                OasisBottomBar(
                    onAskAiClick = { openAskAi(null) },
                    askAiButtonShown = showFloatingAskAi,
                    pageActionsButtonShown = showPageActionsFab,
                    pageUrl = currentUrl,
                    onAddressFocusChange = { addressBarFocused.value = it },
                    addressInputState = addressInputState,
                    onAddressValueChange = { addressInputState = it },
                    historyList = historyList,
                    canGoBack = canGoBack,
                    canGoForward = canGoForward,
                    tabsCount = tabsList.size,
                    pagerState = pagerState,
                    onBackClick = {
                        val wv = webViewsMap[activeTabId]
                        if (wv != null && wv.canGoBack()) wv.goBack()
                    },
                    onReloadClick = {
                        val wv = webViewsMap[activeTabId]
                        if (wv != null) { if (isLoading) wv.stopLoading() else wv.reload() }
                    },
                    isLoading = isLoading,
                    onForwardClick = {
                        val wv = webViewsMap[activeTabId]
                        if (wv != null && wv.canGoForward()) wv.goForward()
                    },
                    onNavigate = { navigateTo(it) },
                    // Bottom bar buttons now open the floating Haven and Notes panels.
                    onTabsClick = { togglePanel("haven") },
                    onNewTab = { togglePanel("notes") },
                    onSpeedDialHomeClick = {
                        // The page is released (it would otherwise keep playing and holding memory behind the Speed Dial).
                        swipeRefreshLayoutsMap.remove(activeTabId)?.removeAllViews()
                        webViewsMap.remove(activeTabId)?.let { destroyWebView(it) }
                        activeTab.url = ""
                        activeTab.title = "Speed Dial"
                        activeTab.scrollY = 0
                        currentUrl = ""
                        pageTitle = "Speed Dial"
                        canGoBack = false
                        canGoForward = false
                        isLoading = false
                        renderGeneration++
                        addressInputState = TextFieldValue("")
                    },
                    onAddSpeedDialClick = {
                        initialSpeedDialUrl = activeTab.url
                        initialSpeedDialTitle = if (activeTab.url.isNotBlank()) pageTitle else ""
                        showAddSpeedDialDialog = true
                    },
                    onBookmarkPageClick = {
                        val u = activeTab.url
                        when {
                            u.isBlank() -> Toast.makeText(context, "Open a page first", Toast.LENGTH_SHORT).show()
                            bookmarksList.any { it.url == u } -> Toast.makeText(context, "Already bookmarked", Toast.LENGTH_SHORT).show()
                            else -> {
                                bookmarksList = bookmarksList + BookmarkItem(u, pageTitle)
                                Toast.makeText(context, "Page bookmarked", Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                    pageLoaded = activeTab.url.isNotBlank(),
                    desktopSite = activeTabId in host.desktopTabs,
                    canReopenTab = closedTabs.isNotEmpty(),
                    onFindInPage = { openFind() },
                    onToggleDesktop = { toggleDesktop() },
                    onSharePage = { sharePage() },
                    onCopyLink = { copyPageLink() },
                    onOpenExternal = { openPageExternally() },
                    onPrintPage = { printPage() },
                    onReopenTab = { reopenClosedTab() },
                    onBookmarksClick = { showBookmarksDialog = true },
                    onHistoryClick = { showHistoryDialog = true },
                    onDownloadManagerClick = { showDownloadsDialog = true },
                    onBrowserSettingsClick = { showSettingsDialog = true },
                )
            }
        }

        // Dialogs, the link menu and the fullscreen player, above everything else.
        OasisHostOverlays(
            host = host,
            onOpenLinkHere = { navigateTo(it) },
            onOpenLinkInNewTab = { newTabOpener.value(it) },
            onSaveLinkToNote = { link ->
                scope.launch(Dispatchers.IO) {
                    repository.saveNote(Note(title = pageTitle.ifBlank { link }, bodyText = link))
                    withContext(Dispatchers.Main) { Toast.makeText(context, "Saved to Capsule", Toast.LENGTH_SHORT).show() }
                }
            }
        )
    }
}


/** Older saved toolbar layouts predate "Ask AI"; put it first for them too. */
private fun withAskAiFirst(order: String): String =
    if (order.split(",").any { it.trim() == "ask_ai" }) order else "ask_ai,$order"

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun OasisPreview() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val db = remember {
        androidx.room.Room.inMemoryDatabaseBuilder(context, com.mucephei.app.data.db.AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }
    val repo = remember { NoteRepository(context, db.noteDao()) }
    val pagerState = androidx.compose.foundation.pager.rememberPagerState(pageCount = { 3 })
    com.mucephei.app.theme.GlassMaterialTheme(
        colorScheme = androidx.compose.material3.darkColorScheme(),
        typography = androidx.compose.material3.Typography(),
        glassify = true
    ) {
        Oasis(
            pagerState = pagerState,
            repository = repo
        )
    }
}



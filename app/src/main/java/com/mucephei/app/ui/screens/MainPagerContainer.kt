package com.mucephei.app.ui.screens

import kotlinx.coroutines.delay
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.Alignment
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import android.content.Context
import android.net.Uri
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.mucephei.app.ui.screens.oasis.OasisOpenRequest
import com.mucephei.app.ui.components.swipeRightToOasis
import com.mucephei.app.data.model.NoteTheme
import com.mucephei.app.data.model.ThemePreset
import com.mucephei.app.data.repository.NoteRepository
import com.mucephei.app.sync.P2pSyncEngine
import com.mucephei.app.util.AppSession
import com.mucephei.app.util.preferredHighestRefreshRate
import kotlinx.coroutines.launch

/**
 * Main Pager Container managing 3-page horizontal navigation:
 * - Page 0: Capsule (Notes Feed & main controls)
 * - Page 1: Haven (Clean empty page to the right of Capsule)
 * - Page 2: Oasis (Clean empty page reachable by swiping right from Haven)
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MainPagerContainer(
    repository: NoteRepository,
    p2pEngine: P2pSyncEngine,
    incomingOasisRequest: OasisOpenRequest? = null,
    onIncomingOasisConsumed: () -> Unit = {},
    incomingNoteId: String? = null,
    onIncomingNoteConsumed: () -> Unit = {},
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
    externalHavenRequest: HavenRequest? = null,
    onExternalRequestConsumed: () -> Unit = {}
) {
    val scope = rememberCoroutineScope()
    val initialWebUrl = incomingOasisRequest?.url
    var oasisInitialUrl by remember { mutableStateOf<String?>(null) }
    var oasisOpenRequest by remember { mutableStateOf<OasisOpenRequest?>(incomingOasisRequest) }
    val pagerState = rememberPagerState(
        pageCount = { 3 },
        initialPage = if (incomingOasisRequest != null) 2 else 0
    )

    // Pages are composed lazily. A normal start keeps Capsule and Haven ready (Haven is one swipe away), and
    // Oasis is composed the first time it is opened. When the app is started from Oasis's own launcher icon (or
    // by a link from another app) ONLY Oasis is composed, so the browser appears as fast as possible; Capsule
    // and Haven are composed the first time the user moves towards them. Once a page has been composed it
    // stays composed, so its state (scroll, tabs, chats, an open note) survives swiping away.
    val startedInOasis = incomingOasisRequest != null

    // Started by a link from another app (not the launcher icon): Back with nothing left to go back to leaves the app.
    LaunchedEffect(Unit) { AppSession.exitOnOasisBack = incomingOasisRequest?.url?.isNotBlank() == true }
    var seenOasisPage by remember { mutableStateOf(false) }
    LaunchedEffect(pagerState.settledPage) {
        AppSession.page = pagerState.settledPage
        // Once the person has moved off Oasis themselves they are using the app, so Back is normal again.
        if (pagerState.settledPage == 2) seenOasisPage = true else if (seenOasisPage) AppSession.exitOnOasisBack = false
    }
    var capsuleVisited by remember { mutableStateOf(!startedInOasis) }
    var havenVisited by remember { mutableStateOf(!startedInOasis) }
    var oasisVisited by remember { mutableStateOf(startedInOasis) }
    LaunchedEffect(pagerState.currentPage, pagerState.targetPage) {
        for (p in intArrayOf(pagerState.currentPage, pagerState.targetPage)) {
            when (p) {
                0 -> capsuleVisited = true
                1 -> havenVisited = true
                2 -> oasisVisited = true
            }
        }
    }
    // How far from the current page a composed page can be: this is what the pager has to keep alive.
    val keepAlivePages = run {
        var far = 0
        if (capsuleVisited) far = maxOf(far, kotlin.math.abs(0 - pagerState.currentPage))
        if (havenVisited) far = maxOf(far, kotlin.math.abs(1 - pagerState.currentPage))
        if (oasisVisited) far = maxOf(far, kotlin.math.abs(2 - pagerState.currentPage))
        far
    }
    // First run: the introduction (currently disabled via IntroPrefs.FIRST_LAUNCH_INTRO_ENABLED; the code is kept).
    val hintContext = LocalContext.current
    var showIntro by remember {
        mutableStateOf(initialWebUrl == null && com.mucephei.app.ui.intro.IntroPrefs.shouldAutoShow(hintContext))
    }
    var havenIntroSetup by remember { mutableStateOf<com.mucephei.app.ui.intro.AiSetup?>(null) }
    fun openInOasis(url: String) {
        oasisOpenRequest = OasisOpenRequest(url)
        oasisVisited = true
        scope.launch { pagerState.animateScrollToPage(2) }
    }
    LaunchedEffect(incomingOasisRequest?.nonce) {
        incomingOasisRequest?.let {
            oasisOpenRequest = it
            oasisVisited = true
            // Scroll in our own coroutine: consuming the request changes this effect's key and cancels it,
            // which used to cancel the scroll to Oasis along with it.
            scope.launch { pagerState.animateScrollToPage(2) }
            onIncomingOasisConsumed()
        }
    }

    val capsuleSwipeGuard = remember { com.mucephei.app.ui.components.CapsuleSwipeGuard() }

    // The open note lives here, inside the pager, instead of on a separate screen. Swiping to Haven or
    // Oasis and back finds the note exactly as it was, and Oasis keeps its tabs while a note is open.
    var openNoteId by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(incomingNoteId) {
        incomingNoteId?.let {
            openNoteId = it
            // A note opened from a link may arrive while Haven or Oasis is on screen: bring Capsule forward.
            if (pagerState.currentPage != 0) scope.launch { pagerState.animateScrollToPage(0) }
            onIncomingNoteConsumed()
        }
    }

    var havenIncomingRequest by remember { mutableStateOf<HavenRequest?>(null) }
    var havenIncomingPrompt by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(externalHavenRequest) {
        if (externalHavenRequest != null) {
            havenIncomingRequest = externalHavenRequest
            scope.launch { pagerState.animateScrollToPage(1) }
            onExternalRequestConsumed()
        }
    }

    // The swipe watcher sits above the whole pager so it sees every touch first, whatever is underneath.
    val sendToHaven = remember {
        { text: String ->
            havenIncomingRequest = HavenRequest.TextPrompt(text)
            scope.launch { pagerState.animateScrollToPage(1) }
            Unit
        }
    }
    // Lets the swipe tutorial find (and blur) the Oasis bottom toolbar.
    val swipeTutorialState = remember { com.mucephei.app.ui.intro.SwipeTutorialState() }
    androidx.compose.runtime.CompositionLocalProvider(
        com.mucephei.app.ui.components.LocalCapsuleSwipeGuard provides capsuleSwipeGuard,
        com.mucephei.app.ui.components.LocalSendToHaven provides sendToHaven,
        com.mucephei.app.ui.intro.LocalSwipeTutorial provides swipeTutorialState
    ) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .swipeRightToOasis(
                guard = capsuleSwipeGuard,
                enabled = { pagerState.currentPage == 0 && pagerState.settledPage == 0 }
            ) { scope.launch { pagerState.animateScrollToPage(2) } }
    ) {
        HorizontalPager(
            state = pagerState,
            // Swipe anywhere between Capsule and Haven; Oasis keeps its own bottom-bar swipe.
            userScrollEnabled = pagerState.settledPage != 2 && !capsuleSwipeGuard.locked,
            beyondViewportPageCount = keepAlivePages,
            modifier = Modifier.fillMaxSize().preferredHighestRefreshRate()
        ) { page ->
          // Every page stays composed while off screen, but only the page in view may take focus. Otherwise, when
          // a focused view disappears (a browser tab opening or closing swaps the WebView), Compose hands focus to
          // the first focusable thing in the tree, which can be Haven's input; the pager then scrolls to it, and the
          // user is thrown to Haven. Properties set here are inherited by every focus target inside the page.
          Box(
            modifier = Modifier
                .fillMaxSize()
                .focusProperties {
                    if (pagerState.currentPage != page && pagerState.targetPage != page) canFocus = false
                },
            propagateMinConstraints = true
          ) {
            when (page) {
                0 -> Box(modifier = Modifier.fillMaxSize()) {
                    // Capsule stays composed (scroll, selection, search) while a note is open over it.
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .then(
                                if (openNoteId != null) Modifier
                                    .graphicsLayer { alpha = 0f }
                                    .clearAndSetSemantics { }
                                else Modifier
                            )
                    ) {
                    Capsule(
                        repository = repository,
                        p2pEngine = p2pEngine,
                        currentPreset = currentPreset,
                        currentWallpaperUri = currentWallpaperUri,
                        currentBlurRadius = currentBlurRadius,
                        currentWallpaperAlpha = currentWallpaperAlpha,
                        currentVectorOpacity = currentVectorOpacity,
                        isHideVectors = isHideVectors,
                        isAutoNightMode = isAutoNightMode,
                        fontScale = fontScale,
                        isGridView = isGridView,
                        isGlassifyEnabled = isGlassifyEnabled,
                        onNoteSelected = { openNoteId = it },
                        onCreateNewNote = { openNoteId = NEW_NOTE_ID },
                        onOpenBackupDialog = onOpenBackupDialog,
                        onCustomThemeExtracted = onCustomThemeExtracted,
                        onPresetSelected = onPresetSelected,
                        onWallpaperChanged = onWallpaperChanged,
                        onWallpaperAlphaChanged = onWallpaperAlphaChanged,
                        onVectorOpacityChanged = onVectorOpacityChanged,
                        onHideVectorsToggled = onHideVectorsToggled,
                        onAutoNightModeToggled = onAutoNightModeToggled,
                        onFontScaleChanged = onFontScaleChanged,
                        onGridViewToggled = onGridViewToggled,
                        onGlassifyToggled = onGlassifyToggled,
                        onNavigateToHaven = { request ->
                            havenIncomingRequest = request
                            scope.launch {
                                pagerState.animateScrollToPage(1)
                            }
                        }
                    )
                    }
                    val noteToShow = openNoteId
                    if (noteToShow != null) {
                        Box(modifier = Modifier.fillMaxSize().pointerInput(Unit) {}) {
                            NoteDetailScreen(
                                noteId = if (noteToShow == NEW_NOTE_ID) null else noteToShow,
                                repository = repository,
                                p2pEngine = p2pEngine,
                                onBack = { openNoteId = null },
                                onNavigateToHaven = { request ->
                                    havenIncomingRequest = request
                                    scope.launch { pagerState.animateScrollToPage(1) }
                                },
                                backEnabled = pagerState.currentPage == 0
                            )
                        }
                    }
                }
                1 -> {
                    Haven(
                        pagerState = pagerState,
                        repository = repository,
                        incomingRequest = havenIncomingRequest,
                        incomingPrompt = havenIncomingPrompt,
                        onPromptConsumed = {
                            havenIncomingRequest = null
                            havenIncomingPrompt = null
                        },
                        introSetup = havenIntroSetup,
                        onIntroSetupConsumed = { havenIntroSetup = null },
                        onSearchWithOasis = { query ->
                            openInOasis(com.mucephei.app.ui.screens.oasis.OasisSearch.urlFor(hintContext, query))
                        }
                    )
                }
                2 -> {
                    Oasis(
                        pagerState = pagerState,
                        repository = repository,
                        initialWebUrl = oasisInitialUrl,
                        openRequest = oasisOpenRequest,
                        onNavigateToHaven = { request ->
                            havenIncomingRequest = request
                            scope.launch {
                                pagerState.animateScrollToPage(1)
                            }
                        },
                        onWallpaperChanged = onWallpaperChanged
                    )
                }
            }
          }
        }

        // Swipe in from the left edge of Capsule to jump straight to Oasis. The strip is excluded
        // from the system back gesture, so the swipe is not stolen by "back".
        if (pagerState.settledPage == 0) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .fillMaxHeight()
                    .width(28.dp)
                    .systemGestureExclusion()
                    .pointerInput(Unit) {
                        var travelled = 0f
                        var fired = false
                        detectHorizontalDragGestures(
                            onDragStart = {
                                travelled = 0f
                                fired = false
                            },
                            onDragEnd = { travelled = 0f },
                            onDragCancel = { travelled = 0f },
                            onHorizontalDrag = { change, amount ->
                                change.consume()
                                travelled += amount
                                if (!fired && travelled > 56.dp.toPx()) {
                                    fired = true
                                    scope.launch { pagerState.animateScrollToPage(2) }
                                }
                            }
                        )
                    }
            )
        }

        // Two gentle one-time swipe tips (Capsule, then Oasis). They never take touches.
        com.mucephei.app.ui.intro.SwipeTutorialOverlay(
            pagerState = pagerState,
            state = swipeTutorialState,
            blocked = showIntro,
            noteOpen = openNoteId != null
        )

        if (showIntro) {
            com.mucephei.app.ui.intro.IntroDialog(
                onPresetSelected = onPresetSelected,
                onAutoNightModeToggled = onAutoNightModeToggled,
                onFinished = { setup ->
                    showIntro = false
                    if (setup != com.mucephei.app.ui.intro.AiSetup.LATER) {
                        havenIntroSetup = setup
                        scope.launch { pagerState.animateScrollToPage(1) }
                    }
                }
            )
        }
    }
    }
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun MainPagerContainerPreview() {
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
        MainPagerContainer(
            repository = repo,
            p2pEngine = p2p,
            onNoteSelected = {},
            onCreateNewNote = {},
            onOpenBackupDialog = {},
            onCustomThemeExtracted = {}
        )
    }
}

private const val NEW_NOTE_ID = "new"

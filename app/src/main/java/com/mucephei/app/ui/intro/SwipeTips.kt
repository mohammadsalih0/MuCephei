package com.mucephei.app.ui.intro

import android.content.Context
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/** Remembers which of the two swipe tips have already been shown, so each one appears only once. */
object SwipeTips {
    private const val PREFS = "app_hints"
    private const val KEY_CAPSULE = "tip_capsule_swipe_v1"
    private const val KEY_OASIS = "tip_oasis_bar_v1"

    /** Set to false to switch the tips off completely. */
    const val ENABLED = true

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun capsuleDone(context: Context) = prefs(context).getBoolean(KEY_CAPSULE, false)
    fun oasisDone(context: Context) = prefs(context).getBoolean(KEY_OASIS, false)
    fun setCapsuleDone(context: Context) = prefs(context).edit().putBoolean(KEY_CAPSULE, true).apply()
    fun setOasisDone(context: Context) = prefs(context).edit().putBoolean(KEY_OASIS, true).apply()
}

private const val SHOW_DELAY_MS = 1800L
private const val SHOW_FOR_MS = 12000L

/**
 * Two gentle, one-time tutorials that teach the swipes between the three screens (visuals in SwipeTutorialUi.kt):
 *  1. On Capsule: the screen dims, glass half circles pulse at both edges and a hand slides left and right.
 *  2. On Oasis: everything but the bottom toolbar dims, the toolbar is blurred, and the hand slides along it.
 *
 * They are only suggestions. The overlays never take touches, the app underneath stays fully usable, and a
 * card disappears by itself after a few seconds or the moment the user starts swiping on their own. A tip is
 * remembered as seen once it has been shown (or once the user has swiped without needing it), and then never returns.
 *
 * [blocked] holds the tips back while something else is in charge of the screen (the intro); [noteOpen] holds back
 * the Capsule tip while a note is open over it.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SwipeTutorialOverlay(
    pagerState: PagerState,
    state: SwipeTutorialState,
    blocked: Boolean = false,
    noteOpen: Boolean = false
) {
    if (!SwipeTips.ENABLED) return
    val context = LocalContext.current
    var capsuleDone by remember { mutableStateOf(SwipeTips.capsuleDone(context)) }
    var oasisDone by remember { mutableStateOf(SwipeTips.oasisDone(context)) }
    var showCapsule by remember { mutableStateOf(false) }
    var showOasis by remember { mutableStateOf(false) }
    // While the keyboard is up the address bar is being typed in, so do not point at it.
    val keyboardUp = WindowInsets.ime.getBottom(LocalDensity.current) > 0

    // Tip 1: Capsule.
    LaunchedEffect(capsuleDone, blocked, noteOpen) {
        showCapsule = false
        if (capsuleDone || blocked || noteOpen) return@LaunchedEffect
        snapshotFlow { pagerState.currentPage == 0 && !pagerState.isScrollInProgress }.first { it }
        delay(SHOW_DELAY_MS)
        if (pagerState.currentPage != 0 || pagerState.isScrollInProgress) {
            // The user already found the swipe on their own.
            SwipeTips.setCapsuleDone(context); capsuleDone = true
            return@LaunchedEffect
        }
        showCapsule = true
        withTimeoutOrNull(SHOW_FOR_MS) {
            snapshotFlow { pagerState.isScrollInProgress || pagerState.currentPage != 0 }.first { it }
        }
        showCapsule = false
        SwipeTips.setCapsuleDone(context)
        capsuleDone = true
    }

    // Tip 2: Oasis.
    LaunchedEffect(oasisDone, blocked, keyboardUp) {
        showOasis = false
        if (oasisDone || blocked || keyboardUp) return@LaunchedEffect
        snapshotFlow { pagerState.currentPage == 2 && !pagerState.isScrollInProgress }.first { it }
        delay(SHOW_DELAY_MS)
        if (pagerState.currentPage != 2 || pagerState.isScrollInProgress) {
            // Left Oasis already: try again on the next visit rather than burning the tip.
            return@LaunchedEffect
        }
        showOasis = true
        withTimeoutOrNull(SHOW_FOR_MS) {
            snapshotFlow { pagerState.isScrollInProgress || pagerState.currentPage != 2 }.first { it }
        }
        showOasis = false
        SwipeTips.setOasisDone(context)
        oasisDone = true
    }

    // While the Oasis tip is up the toolbar is blurred (instead of dimmed); the toolbar reads this flag.
    LaunchedEffect(showOasis) { state.oasisBarBlurred = showOasis }
    DisposableEffect(state) { onDispose { state.oasisBarBlurred = false } }

    // No pointer handling anywhere in here, so every touch falls straight through to the app below.
    Box(modifier = Modifier.fillMaxSize()) {
        CapsuleSwipeTutorial(visible = showCapsule)
        OasisSwipeTutorial(
            visible = showOasis,
            barBounds = state.oasisBarBounds,
            barCorner = state.oasisBarCorner
        )
    }
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun SwipeTutorialOverlayPreview() {
    SwipeTutorialOverlay(
        pagerState = androidx.compose.foundation.pager.rememberPagerState { 3 },
        state = com.mucephei.app.ui.intro.SwipeTutorialState()
    )
}

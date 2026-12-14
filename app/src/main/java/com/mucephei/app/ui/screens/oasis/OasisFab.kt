package com.mucephei.app.ui.screens.oasis

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.FindInPage
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import com.mucephei.app.theme.LocalGlassTheme
import com.mucephei.app.theme.glowingBorder
import com.mucephei.app.theme.glowingFabAura
import com.mucephei.app.ui.components.GlassIconButton
import com.mucephei.app.ui.components.QuickAction
import com.mucephei.app.ui.components.floatingBackingCircle
import kotlinx.coroutines.delay

/**
 * Oasis's own floating button, the counterpart of Capsule's "new note" feather.
 *
 * Capsule's button needs a press-and-hold to unfold its quick actions. This one does not: a single tap unfolds
 * them at once, in the same glass look and the same animation. From top to bottom:
 * Reload, Find in page, Back, Share. Tapping an action runs it and folds the stack away; tapping the button again
 * (or the system Back, or waiting a few seconds) folds it too.
 *
 * The caller puts this inside [com.mucephei.app.ui.components.MovableFloating], so it can be dragged, tucked away
 * and switched off in Settings like the Ask AI button. The actions open in a popup, not in the layout: the button's
 * own size never changes, so the drag grip stays put, and the stack opens upward or downward depending on where
 * the button has been moved to.
 */
private class FabMenuPositioner(private val above: Boolean, private val gapPx: Int) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize
    ): IntOffset {
        val x = (anchorBounds.right - popupContentSize.width).coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0))
        val y = if (above) anchorBounds.top - popupContentSize.height - gapPx else anchorBounds.bottom + gapPx
        return IntOffset(x, y.coerceIn(0, (windowSize.height - popupContentSize.height).coerceAtLeast(0)))
    }
}

@Composable
fun OasisFabCluster(
    isLoading: Boolean,
    canGoBack: Boolean,
    onReload: () -> Unit,
    onFindInPage: () -> Unit,
    onBack: () -> Unit,
    onShare: () -> Unit,
    modifier: Modifier = Modifier
) {
    val spec = LocalGlassTheme.current
    val primary = if (spec.enabled) spec.glowColor else MaterialTheme.colorScheme.primary
    val haptics = LocalHapticFeedback.current

    var menuOpen by remember { mutableStateOf(false) }
    val bounds = remember { arrayOfNulls<Rect>(4) } // only needed by the shared QuickAction row; no hover here

    val latestReload by rememberUpdatedState(onReload)
    val latestFind by rememberUpdatedState(onFindInPage)
    val latestBack by rememberUpdatedState(onBack)
    val latestShare by rememberUpdatedState(onShare)

    // Left open and untouched: fold away after a few seconds.
    LaunchedEffect(menuOpen) {
        if (menuOpen) {
            delay(8_000)
            menuOpen = false
        }
    }
    BackHandler(enabled = menuOpen) { menuOpen = false }

    val metrics = LocalContext.current.resources.displayMetrics
    var fabCenterY by remember { mutableStateOf(Float.MAX_VALUE) }
    // In the lower half of the screen the actions open upward (nearest the thumb); in the upper half, downward.
    val opensAbove = fabCenterY > metrics.heightPixels / 2f
    val menuState = remember { MutableTransitionState(false) }
    menuState.targetState = menuOpen

    Box(modifier = modifier) {
        if (menuState.currentState || menuState.targetState) {
            Popup(
                popupPositionProvider = remember(opensAbove) { FabMenuPositioner(opensAbove, (12 * metrics.density).toInt()) },
                properties = PopupProperties(focusable = false)
            ) {
                AnimatedVisibility(
                    visibleState = menuState,
                    enter = fadeIn() + scaleIn(initialScale = 0.6f, transformOrigin = TransformOrigin(1f, if (opensAbove) 1f else 0f)) +
                        expandVertically(expandFrom = if (opensAbove) Alignment.Bottom else Alignment.Top),
                    exit = fadeOut() + scaleOut(targetScale = 0.6f, transformOrigin = TransformOrigin(1f, if (opensAbove) 1f else 0f)) +
                        shrinkVertically(shrinkTowards = if (opensAbove) Alignment.Bottom else Alignment.Top)
                ) {
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.padding(horizontal = 2.dp)
                ) {
                    QuickAction(index = 0, label = if (isLoading) "Stop" else "Reload", hovered = false, showLabel = true, primary = primary, bounds = bounds, solidLabel = true) {
                        GlassIconButton(
                            onClick = { menuOpen = false; latestReload() },
                            icon = if (isLoading) Icons.Rounded.Close else Icons.Rounded.Refresh,
                            contentDescription = if (isLoading) "Stop loading" else "Reload page",
                            tint = primary,
                            modifier = Modifier.floatingBackingCircle()
                        )
                    }
                    QuickAction(index = 1, label = "Find in page", hovered = false, showLabel = true, primary = primary, bounds = bounds, solidLabel = true) {
                        GlassIconButton(
                            onClick = { menuOpen = false; latestFind() },
                            icon = Icons.Rounded.FindInPage,
                            contentDescription = "Find in page",
                            tint = primary,
                            modifier = Modifier.floatingBackingCircle()
                        )
                    }
                    QuickAction(index = 2, label = "Back", hovered = false, showLabel = true, primary = primary, bounds = bounds, solidLabel = true) {
                        GlassIconButton(
                            onClick = { if (canGoBack) { menuOpen = false; latestBack() } },
                            icon = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Go back",
                            tint = primary.copy(alpha = if (canGoBack) 1f else 0.4f),
                            modifier = Modifier.floatingBackingCircle().graphicsLayer { alpha = if (canGoBack) 1f else 0.6f }
                        )
                    }
                    QuickAction(index = 3, label = "Share", hovered = false, showLabel = true, primary = primary, bounds = bounds, solidLabel = true) {
                        GlassIconButton(
                            onClick = { menuOpen = false; latestShare() },
                            icon = Icons.Rounded.Share,
                            contentDescription = "Share page",
                            tint = primary,
                            modifier = Modifier.floatingBackingCircle()
                        )
                    }
                }
                }
            }
        }

        // The button itself: same glowing round button as Capsule's, one tap to unfold or fold.
        Box(
            modifier = Modifier
                .size(60.dp)
                .onGloballyPositioned { fabCenterY = it.positionInRoot().y + it.size.height / 2f }
                .then(if (spec.enabled) Modifier.glowingFabAura(primary, intensity = spec.glowIntensity + 0.2f) else Modifier)
                // Solid under the glass, so the page behind it never shows through the button.
                .floatingBackingCircle()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    role = Role.Button,
                    onClickLabel = if (menuOpen) "Hide page actions" else "Show page actions"
                ) {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    menuOpen = !menuOpen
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
                        imageVector = if (menuOpen) Icons.Rounded.Close else Icons.Rounded.Explore,
                        contentDescription = if (menuOpen) "Hide page actions" else "Page actions",
                        modifier = Modifier.size(28.dp)
                    )
                }
            }
        }
    }
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun OasisFabClusterPreview() {
    OasisFabCluster(
        isLoading = false,
        canGoBack = false,
        onReload = {},
        onFindInPage = {},
        onBack = {},
        onShare = {}
    )
}

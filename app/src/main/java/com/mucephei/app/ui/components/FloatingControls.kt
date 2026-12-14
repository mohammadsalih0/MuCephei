package com.mucephei.app.ui.components

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.mucephei.app.theme.glassPill
import kotlin.math.roundToInt

/**
 * A solid-ish backing under a floating pill. Real see-through blur of a WebView or of text is not
 * possible in Compose, so the pill is made mostly opaque instead: whatever is behind it (page text, a
 * note) no longer shows through the label.
 */
@Composable
fun Modifier.floatingBacking(cornerRadius: androidx.compose.ui.unit.Dp, alpha: Float = 0.86f): Modifier =
    this.background(
        MaterialTheme.colorScheme.surface.copy(alpha = alpha),
        RoundedCornerShape(cornerRadius)
    )

/** The same backing for the round collapsed handle and other small floating buttons. */
@Composable
fun Modifier.floatingBackingCircle(): Modifier =
    this.background(MaterialTheme.colorScheme.surface.copy(alpha = 0.86f), CircleShape)

/**
 * Lets the user move or tuck away a group of floating buttons.
 *  - Drag the grip on the right to move the group anywhere on screen; the spot is remembered.
 *  - Tap the arrow beside it to tuck the group into a small round tab; tap the tab to bring it back.
 *  - Long-press the tab to put the buttons back in their original place.
 * Each screen keeps its own position and tucked state under [prefsKey].
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun BoxScope.MovableFloating(
    prefsKey: String,
    alignment: Alignment,
    basePadding: PaddingValues,
    tabIcon: androidx.compose.ui.graphics.vector.ImageVector = AppIcons.Sparkles,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("floating_controls", Context.MODE_PRIVATE) }
    var ox by remember { mutableFloatStateOf(prefs.getFloat("$prefsKey.x", 0f)) }
    var oy by remember { mutableFloatStateOf(prefs.getFloat("$prefsKey.y", 0f)) }
    var tucked by remember { mutableStateOf(prefs.getBoolean("$prefsKey.tucked", false)) }
    var rootPos by remember { mutableStateOf(Offset.Zero) }
    var boxSize by remember { mutableStateOf(Size.Zero) }
    val accent = glassAccent()
    val density = LocalDensity.current
    val screenW = with(density) { LocalConfiguration.current.screenWidthDp.dp.toPx() }
    val screenH = with(density) { LocalConfiguration.current.screenHeightDp.dp.toPx() }

    fun save() {
        prefs.edit().putFloat("$prefsKey.x", ox).putFloat("$prefsKey.y", oy).putBoolean("$prefsKey.tucked", tucked).apply()
    }

    fun moveBy(d: Offset) {
        // Keep the whole group on screen, whatever the alignment it started from.
        val targetX = (rootPos.x + d.x).coerceIn(0f, (screenW - boxSize.width).coerceAtLeast(0f))
        val targetY = (rootPos.y + d.y).coerceIn(0f, (screenH - boxSize.height).coerceAtLeast(0f))
        ox += targetX - rootPos.x
        oy += targetY - rootPos.y
        rootPos = Offset(targetX, targetY)
    }

    Box(
        modifier = Modifier
            .align(alignment)
            .padding(basePadding)
            .offset { IntOffset(ox.roundToInt(), oy.roundToInt()) }
            .onGloballyPositioned {
                rootPos = it.positionInRoot()
                boxSize = Size(it.size.width.toFloat(), it.size.height.toFloat())
            }
    ) {
        if (tucked) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(42.dp)
                    .floatingBackingCircle()
                    .glassPill(cornerRadius = 21.dp, emphasis = 0.8f, tint = accent)
                    .clip(CircleShape)
                    .combinedClickable(
                        onClick = {
                            tucked = false
                            save()
                        },
                        onLongClick = {
                            ox = 0f
                            oy = 0f
                            tucked = false
                            save()
                        }
                    )
            ) {
                Icon(tabIcon, contentDescription = "Show floating buttons", tint = accent, modifier = Modifier.size(20.dp))
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                content()
                Spacer(modifier = Modifier.width(4.dp))
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(width = 28.dp, height = 46.dp)
                        .floatingBacking(14.dp)
                        .glassPill(cornerRadius = 14.dp, emphasis = 0.5f, tint = accent)
                        .clip(RoundedCornerShape(14.dp))
                        .pointerInput(Unit) {
                            detectTapGestures(onTap = {
                                tucked = true
                                save()
                            })
                        }
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDragEnd = { save() },
                                onDragCancel = { save() }
                            ) { change, amount ->
                                change.consume()
                                moveBy(amount)
                            }
                        }
                ) {
                    // Grip: drag to move. A tap tucks the buttons away.
                    Icon(
                        Icons.Rounded.DragIndicator,
                        contentDescription = "Drag to move, tap to hide",
                        tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun MovableFloatingPreview() {
    androidx.compose.foundation.layout.Box {
        MovableFloating(
            prefsKey = "Preview",
            alignment = androidx.compose.ui.Alignment.Center,
            basePadding = androidx.compose.foundation.layout.PaddingValues(androidx.compose.ui.unit.Dp(0f)),
            content = {}
        )
    }
}

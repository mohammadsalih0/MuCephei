package com.mucephei.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.mucephei.app.theme.HandwritingTypography
import com.mucephei.app.theme.glassGlow
import com.mucephei.app.theme.glassPill
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.roundToInt

enum class DropMode { NONE, MERGE, BEFORE, AFTER }

/** One list/grid cell in the coordinates of the list viewport. */
data class DragItem(val key: String, val offset: Offset, val size: Size)

/** Everything the UI needs to know about a drag in progress. */
class NoteDragState {
    var active by mutableStateOf(false)
    var draggedIds by mutableStateOf<List<String>>(emptyList())

    /** Finger position in list-viewport coordinates. */
    var pointer by mutableStateOf(Offset.Zero)
    var targetKey by mutableStateOf<String?>(null)
    var mode by mutableStateOf(DropMode.NONE)

    fun reset() {
        active = false
        draggedIds = emptyList()
        targetKey = null
        mode = DropMode.NONE
    }
}

/**
 * Long-press then drag a card to reorder it, or drop it on another card to make a folder.
 *
 * Put this on the list / grid itself. It watches in the Initial pass, so once the long press
 * fires, the drag belongs to it and the list does not scroll underneath the finger; a normal
 * swipe (moving before the long press) is left alone, so scrolling still works.
 *
 *  - [items] gives the visible cells; keys starting with "folder:" are folder cards.
 *  - [onStart] returns the ids that move together (the whole selection, or just the pressed note).
 *  - [onDrop] is called with where it landed.
 */
@Composable
fun Modifier.noteDragReorder(
    state: NoteDragState,
    items: () -> List<DragItem>,
    isNote: (String) -> Boolean,
    onStart: (pressedKey: String) -> List<String>,
    onDrop: (draggedIds: List<String>, targetKey: String?, mode: DropMode) -> Unit
): Modifier {
    // The gesture block below lives as long as `state`; these keep it calling the newest lambdas
    // (current notes, folders and selection) instead of the ones from the first composition.
    val items by androidx.compose.runtime.rememberUpdatedState(items)
    val isNote by androidx.compose.runtime.rememberUpdatedState(isNote)
    val onStart by androidx.compose.runtime.rememberUpdatedState(onStart)
    val onDrop by androidx.compose.runtime.rememberUpdatedState(onDrop)
    return this.pointerInput(state) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val slop = viewConfiguration.touchSlop

        // 1. Wait for a long press without moving.
        var cancelled = false
        withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull { it.id == down.id }
                if (change == null || change.changedToUpIgnoreConsumed() ||
                    (change.position - down.position).getDistance() > slop
                ) {
                    cancelled = true
                    return@withTimeoutOrNull
                }
            }
        }
        if (cancelled) return@awaitEachGesture

        // 2. Which card is under the finger?
        val pressed = items().firstOrNull { item ->
            down.position.x >= item.offset.x && down.position.x <= item.offset.x + item.size.width &&
                down.position.y >= item.offset.y && down.position.y <= item.offset.y + item.size.height
        }
        if (pressed == null || !isNote(pressed.key)) return@awaitEachGesture

        val ids = onStart(pressed.key)
        if (ids.isEmpty()) return@awaitEachGesture
        state.active = true
        state.draggedIds = ids
        state.pointer = down.position

        // 3. Follow the finger until it lifts.
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val change = event.changes.firstOrNull { it.id == down.id }
            if (change == null) {
                state.reset()
                return@awaitEachGesture
            }
            change.consume()
            state.pointer = change.position

            val hit = items().firstOrNull { item ->
                item.key !in ids &&
                    change.position.x >= item.offset.x && change.position.x <= item.offset.x + item.size.width &&
                    change.position.y >= item.offset.y && change.position.y <= item.offset.y + item.size.height
            }
            if (hit == null) {
                state.targetKey = null
                state.mode = DropMode.NONE
            } else {
                state.targetKey = hit.key
                state.mode = if (hit.key.startsWith("folder:")) {
                    DropMode.MERGE
                } else {
                    val fy = (change.position.y - hit.offset.y) / hit.size.height
                    when {
                        fy < 0.28f -> DropMode.BEFORE
                        fy > 0.72f -> DropMode.AFTER
                        else -> DropMode.MERGE
                    }
                }
            }

            if (change.changedToUpIgnoreConsumed() || !change.pressed) {
                val target = state.targetKey
                val mode = state.mode
                state.reset()
                onDrop(ids, target, mode)
                return@awaitEachGesture
            }
        }
    }
    }
}

/**
 * Drawn over the list while dragging: dims the cards being moved, marks the drop target (a glowing
 * outline to make a folder, a line to insert before / after) and shows what the finger is holding.
 */
@Composable
fun NoteDragOverlay(
    state: NoteDragState,
    items: () -> List<DragItem>,
    titleOf: (String) -> String,
    accent: Color
) {
    if (!state.active) return
    val all = items()
    val target = all.firstOrNull { it.key == state.targetKey }
    val mode = state.mode
    val density = androidx.compose.ui.platform.LocalDensity.current

    Box(
        modifier = Modifier
            .fillMaxSize()
            .drawBehind {
                // Cards being moved: dimmed in place.
                all.filter { it.key in state.draggedIds }.forEach {
                    drawRoundRect(
                        color = Color.Black.copy(alpha = 0.40f),
                        topLeft = it.offset,
                        size = it.size,
                        cornerRadius = CornerRadius(22.dp.toPx())
                    )
                }
                if (target != null) {
                    when (mode) {
                        DropMode.MERGE -> {
                            drawRoundRect(
                                color = accent.copy(alpha = 0.18f),
                                topLeft = target.offset,
                                size = target.size,
                                cornerRadius = CornerRadius(22.dp.toPx())
                            )
                            drawRoundRect(
                                color = accent,
                                topLeft = target.offset,
                                size = target.size,
                                cornerRadius = CornerRadius(22.dp.toPx()),
                                style = Stroke(width = 3.dp.toPx())
                            )
                        }
                        DropMode.BEFORE, DropMode.AFTER -> {
                            val y = if (mode == DropMode.BEFORE) target.offset.y else target.offset.y + target.size.height
                            val inset = 14.dp.toPx()
                            drawRoundRect(
                                color = accent.copy(alpha = 0.35f),
                                topLeft = Offset(target.offset.x + inset, y - 5.dp.toPx()),
                                size = Size(target.size.width - inset * 2, 10.dp.toPx()),
                                cornerRadius = CornerRadius(5.dp.toPx())
                            )
                            drawRoundRect(
                                color = accent,
                                topLeft = Offset(target.offset.x + inset, y - 2.dp.toPx()),
                                size = Size(target.size.width - inset * 2, 4.dp.toPx()),
                                cornerRadius = CornerRadius(2.dp.toPx())
                            )
                        }
                        DropMode.NONE -> Unit
                    }
                }
            }
    ) {
        if (target != null && mode == DropMode.MERGE) {
            val label = if (target.key.startsWith("folder:")) "Move into folder" else "Drop to make a folder"
            Text(
                text = label,
                style = HandwritingTypography.labelMedium,
                color = Color.White,
                modifier = Modifier
                    .offset {
                        IntOffset(
                            (target.offset.x + target.size.width / 2f - with(density) { 70.dp.toPx() }).roundToInt(),
                            (target.offset.y - with(density) { 14.dp.toPx() }).roundToInt()
                        )
                    }
                    .background(accent.copy(alpha = 0.92f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            )
        }

        // What the finger is holding.
        val first = state.draggedIds.firstOrNull()
        if (first != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .offset {
                        IntOffset(
                            (state.pointer.x - with(density) { 90.dp.toPx() }).roundToInt(),
                            (state.pointer.y - with(density) { 70.dp.toPx() }).roundToInt()
                        )
                    }
                    .glassGlow(cornerRadius = 20.dp, color = accent, blur = 22.dp, dy = 8.dp, alpha = 0.55f)
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.92f), RoundedCornerShape(20.dp))
                    .border(1.dp, accent.copy(alpha = 0.7f), RoundedCornerShape(20.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Text(
                    text = titleOf(first).ifBlank { "Untitled" }.take(26),
                    style = HandwritingTypography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1
                )
                if (state.draggedIds.size > 1) {
                    Text(
                        text = "+${state.draggedIds.size - 1}",
                        style = HandwritingTypography.labelLarge,
                        color = Color.White,
                        modifier = Modifier
                            .padding(start = 8.dp)
                            .background(accent, CircleShape)
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
            }
        }
    }
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun NoteDragOverlayPreview() {
    NoteDragOverlay(
        state = NoteDragState(),
        items = { emptyList() },
        titleOf = { "" },
        accent = Color.Cyan
    )
}


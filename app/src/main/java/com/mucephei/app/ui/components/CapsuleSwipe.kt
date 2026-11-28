package com.mucephei.app.ui.components

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/** Lets a horizontally scrolling area inside Capsule (the folder chips) keep its own swipes. */
class CapsuleSwipeGuard {
    var blocked = false

    /** True while text is being selected: no page swipe may start, however the drag looks. */
    var locked by androidx.compose.runtime.mutableStateOf(false)
}

val LocalCapsuleSwipeGuard = staticCompositionLocalOf<CapsuleSwipeGuard?> { null }

/** Put on a horizontal scroller so a rightward drag on it scrolls it instead of jumping to Oasis. */
@Composable
fun Modifier.blockCapsuleSwipe(): Modifier {
    val guard = LocalCapsuleSwipeGuard.current ?: return this
    return this.pointerInput(guard) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            guard.blocked = true
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
            } while (event.changes.any { it.pressed })
            guard.blocked = false
        }
    }
}

/**
 * For a horizontal scroller that sits on a note card (the photo strip, a code block): while it is scrolled away
 * from its start, a rightward drag on it scrolls it back instead of being taken as "go to Oasis". Sitting at its
 * start it lets the swipe through, so the card still behaves like the rest of the feed there.
 */
@Composable
fun Modifier.blockCapsuleSwipe(whenScrolled: androidx.compose.foundation.ScrollState): Modifier {
    val guard = LocalCapsuleSwipeGuard.current ?: return this
    return this.pointerInput(guard, whenScrolled) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            // Decided once, when the finger lands: a scroll that began mid-strip stays this strip's for the whole drag.
            val block = whenScrolled.value > 0
            if (block) guard.blocked = true
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
            } while (event.changes.any { it.pressed })
            if (block) guard.blocked = false
        }
    }
}

/**
 * A rightward swipe from anywhere on the screen runs [onTrigger] (Capsule -> Oasis). It watches touches
 * in the Initial pass, before the notes list or cards see them, so nothing underneath can swallow it.
 * It stays out of the way of vertical scrolling, leftward swipes (those go to Haven), long-press drags,
 * two-finger gestures and anything marked with [blockCapsuleSwipe].
 */
@Composable
fun Modifier.swipeRightToOasis(
    guard: CapsuleSwipeGuard,
    enabled: () -> Boolean,
    onTrigger: () -> Unit
): Modifier {
    val config = LocalViewConfiguration.current
    return this.pointerInput(guard) {
        val slop = config.touchSlop
        val trigger = 48.dp.toPx()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (!enabled() || guard.locked) return@awaitEachGesture
            var dx = 0f
            var dy = 0f
            var claimed = false
            var fired = false
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (event.changes.size > 1) return@awaitEachGesture
                val c = event.changes.firstOrNull { it.id == down.id } ?: return@awaitEachGesture
                if (!c.pressed) return@awaitEachGesture
                val d = c.position - c.previousPosition
                dx += d.x
                dy += d.y
                if (!claimed) {
                    if (guard.blocked || guard.locked) return@awaitEachGesture
                    // Held still too long: this is a long press (drag to reorder, select...), not a swipe.
                    if (c.uptimeMillis - down.uptimeMillis > config.longPressTimeoutMillis) return@awaitEachGesture
                    if (abs(dy) > slop * 1.5f && abs(dy) > abs(dx)) return@awaitEachGesture
                    if (dx < -slop) return@awaitEachGesture
                    if (dx > slop && dx > abs(dy) * 1.2f) claimed = true
                }
                if (claimed) {
                    c.consume()
                    if (!fired && dx > trigger) {
                        fired = true
                        onTrigger()
                    }
                }
            }
        }
    }
}

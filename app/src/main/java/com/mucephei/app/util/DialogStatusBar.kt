package com.mucephei.app.util

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

/**
 * A dialog is its own window, and its window brings the status bar back even when the activity's is
 * hidden. Call this first inside a Dialog's content to hide it there too.
 */
@Composable
fun HideStatusBarInDialog() {
    val view = LocalView.current
    SideEffect {
        val window = (view.parent as? DialogWindowProvider)?.window ?: return@SideEffect
        val controller = WindowCompat.getInsetsController(window, view)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.statusBars())
    }
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun HideStatusBarInDialogPreview() {
    HideStatusBarInDialog()
}

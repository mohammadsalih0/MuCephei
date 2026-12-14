package com.mucephei.app.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.mucephei.app.sync.P2pSyncEngine
import com.mucephei.app.sync.isLinked
import com.mucephei.app.theme.HandwritingTypography

/**
 * The shared canvas for two paired phones: the same page, tools, colours, shapes, eraser, undo and paper as the
 * note sketch pad, with every stroke appearing on the other screen while it is being drawn.
 * "Save to a note" turns the page into a drawing attachment on a new note.
 */
@Composable
fun LiveCollaborativeCanvasDialog(
    p2pEngine: P2pSyncEngine,
    onSaveDrawing: (Bitmap) -> Unit,
    onDismiss: () -> Unit
) {
    val accent = glassAccent()
    val state = remember { SketchState() }
    val hooks = rememberSketchSync(p2pEngine, "live", state)
    val sync by p2pEngine.syncState.collectAsState()

    // If the connection drops the shared page has no partner any more.
    LaunchedEffect(sync.isLinked) { if (!sync.isLinked) onDismiss() }

    GlassDialog(
        title = "Live canvas",
        subtitle = "Drawing with ${sync.peerName ?: "your partner"}",
        icon = Icons.Rounded.Brush,
        onDismiss = onDismiss
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(modifier = Modifier.size(9.dp).background(Color(0xFF6EE7A8), CircleShape))
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "Connected. Strokes appear on both screens as you draw.",
                style = HandwritingTypography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f)
            )
        }
        SketchPad(
            state = state,
            accent = accent,
            hooks = hooks,
            doneLabel = "Save to a note",
            discardLabel = "Close",
            onDone = {
                renderSketchBitmap(state)?.let { onSaveDrawing(it) }
                onDismiss()
            },
            onDiscard = onDismiss
        )
    }
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun LiveCollaborativeCanvasDialogPreview() {
    LiveCollaborativeCanvasDialog(
        p2pEngine = com.mucephei.app.util.PreviewFakes.p2pEngine(),
        onSaveDrawing = {},
        onDismiss = {}
    )
}

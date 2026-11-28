package com.mucephei.app.ui.components

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ColorLens
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.mucephei.app.data.model.MediaItem
import com.mucephei.app.theme.HandwritingTypography
import com.mucephei.app.theme.PaletteEngine
import com.mucephei.app.theme.sketchyBorder

/**
 * Full-screen Image Lightbox Dialog overlay triggered when tapping photo thumbnails in the feed.
 */
@Composable
fun ImageLightboxDialog(
    mediaItem: MediaItem,
    onDismiss: () -> Unit,
    onExtractPalette: (() -> Unit)? = null
) {
    GlassPhotoViewer(images = listOf(mediaItem), startIndex = 0, onDismiss = onDismiss)
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun ImageLightboxDialogPreview() {
    ImageLightboxDialog(
        mediaItem = MediaItem(type = com.mucephei.app.data.model.MediaItemType.PHOTO, uri = ""),
        onDismiss = {}
    )
}


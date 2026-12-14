package com.mucephei.app.ui.components

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.mucephei.app.data.model.MediaItem
import com.mucephei.app.theme.HandwritingTypography

/**
 * Photos of a note laid out side by side, each tappable without opening the note.
 *
 *  - List view ([grid] = false): one row. One photo is shown wide, two share the row, three or
 *    more scroll horizontally as squares.
 *  - Grid view ([grid] = true): the card is narrow, so photos form a 2-column mosaic of up to
 *    four tiles; the last tile shows "+N" when there are more.
 */
@Composable
fun PhotoStrip(
    photos: List<MediaItem>,
    grid: Boolean,
    onPhotoClick: ((MediaItem) -> Unit)?,
    modifier: Modifier = Modifier
) {
    if (photos.isEmpty()) return
    if (grid) {
        GridPhotos(photos, onPhotoClick, modifier)
    } else {
        RowPhotos(photos, onPhotoClick, modifier)
    }
}

@Composable
private fun RowPhotos(
    photos: List<MediaItem>,
    onPhotoClick: ((MediaItem) -> Unit)?,
    modifier: Modifier
) {
    when (photos.size) {
        1 -> PhotoTile(
            photo = photos[0],
            onPhotoClick = onPhotoClick,
            modifier = modifier
                .fillMaxWidth()
                .height(190.dp)
        )
        2 -> Row(
            modifier = modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            photos.forEach { photo ->
                PhotoTile(
                    photo = photo,
                    onPhotoClick = onPhotoClick,
                    modifier = Modifier
                        .weight(1f)
                        .height(150.dp)
                )
            }
        }
        else -> {
            val scroll = rememberScrollState()
            Row(
            modifier = modifier
                .fillMaxWidth()
                // Scrolled along the strip, a rightward drag brings the first photos back; it must not jump to Oasis.
                .blockCapsuleSwipe(scroll)
                .horizontalScroll(scroll),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            photos.forEach { photo ->
                PhotoTile(
                    photo = photo,
                    onPhotoClick = onPhotoClick,
                    modifier = Modifier.size(132.dp)
                )
            }
            }
        }
    }
}

@Composable
private fun GridPhotos(
    photos: List<MediaItem>,
    onPhotoClick: ((MediaItem) -> Unit)?,
    modifier: Modifier
) {
    if (photos.size == 1) {
        PhotoTile(
            photo = photos[0],
            onPhotoClick = onPhotoClick,
            modifier = modifier
                .fillMaxWidth()
                .aspectRatio(4f / 3f)
        )
        return
    }
    val shown = photos.take(4)
    val extra = photos.size - shown.size
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        shown.chunked(2).forEachIndexed { rowIndex, rowPhotos ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                rowPhotos.forEachIndexed { colIndex, photo ->
                    val isLastTile = rowIndex * 2 + colIndex == shown.lastIndex
                    PhotoTile(
                        photo = photo,
                        onPhotoClick = onPhotoClick,
                        overflowCount = if (isLastTile) extra else 0,
                        modifier = Modifier
                            .weight(1f)
                            .aspectRatio(1f)
                    )
                }
                if (rowPhotos.size == 1) {
                    // Keep a lone tile the same size as its neighbours.
                    Box(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun PhotoTile(
    photo: MediaItem,
    onPhotoClick: ((MediaItem) -> Unit)?,
    modifier: Modifier = Modifier,
    overflowCount: Int = 0
) {
    val context = LocalContext.current
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .border(1.dp, Color.White.copy(alpha = 0.18f), shape)
            .then(if (onPhotoClick != null) Modifier.clickable { onPhotoClick(photo) } else Modifier)
    ) {
        AsyncImage(
            model = ImageRequest.Builder(context)
                .data(rememberThumbModel(photo.uri, 480))
                .memoryCacheKey("thumb:${photo.uri}:480")
                .crossfade(false)
                .size(480, 480)
                .build(),
            contentDescription = photo.metadata.description ?: "Photo",
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        if (overflowCount > 0) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.45f)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "+$overflowCount",
                    style = HandwritingTypography.titleMedium,
                    color = Color.White
                )
            }
        }
    }
}


/** A video in a feed card: thumbnail (or a tinted placeholder), glass play button, duration badge. */
@Composable
fun VideoTile(
    video: MediaItem,
    onVideoClick: ((MediaItem) -> Unit)?,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val shape = RoundedCornerShape(18.dp)
    val accent = com.mucephei.app.ui.components.glassAccent()
    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f)
            .clip(shape)
            .border(1.dp, Color.White.copy(alpha = 0.18f), shape)
            .then(if (onVideoClick != null) Modifier.clickable { onVideoClick(video) } else Modifier)
    ) {
        if (!video.metadata.thumbnailUri.isNullOrBlank()) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(rememberThumbModel(video.metadata.thumbnailUri, 640))
                    .memoryCacheKey("thumb:${video.metadata.thumbnailUri}:640")
                    .crossfade(false)
                    .size(640, 360)
                    .build(),
                contentDescription = "Video thumbnail",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        androidx.compose.ui.graphics.Brush.linearGradient(
                            listOf(accent.copy(alpha = 0.55f), Color(0xFF14152B))
                        )
                    )
            )
        }
        // Soft vignette so the controls stay legible on bright frames.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    androidx.compose.ui.graphics.Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 0.10f),
                        1f to Color.Black.copy(alpha = 0.45f)
                    )
                )
        )
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .size(54.dp)
                .background(Color.White.copy(alpha = 0.16f), CircleShape)
                .border(1.dp, Color.White.copy(alpha = 0.55f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            androidx.compose.material3.Icon(
                imageVector = androidx.compose.material.icons.Icons.Rounded.PlayArrow,
                contentDescription = "Play video",
                tint = Color.White,
                modifier = Modifier.size(32.dp)
            )
        }
        val seconds = video.metadata.durationSec
        if (seconds != null && seconds > 0) {
            Text(
                text = String.format("%d:%02d", seconds / 60, seconds % 60),
                style = HandwritingTypography.labelSmall,
                color = Color.White,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(8.dp)
                    .background(Color.Black.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            )
        }
    }
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun PhotoStripPreview() {
    PhotoStrip(photos = emptyList(), grid = false, onPhotoClick = null)
}


@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun RowPhotosPreview() {
    RowPhotos(
        photos = listOf(com.mucephei.app.data.model.MediaItem(type = com.mucephei.app.data.model.MediaItemType.PHOTO, uri = "")),
        onPhotoClick = {},
        modifier = androidx.compose.ui.Modifier
    )
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun GridPhotosPreview() {
    GridPhotos(
        photos = listOf(com.mucephei.app.data.model.MediaItem(type = com.mucephei.app.data.model.MediaItemType.PHOTO, uri = "")),
        onPhotoClick = {},
        modifier = androidx.compose.ui.Modifier
    )
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun PhotoTilePreview() {
    PhotoTile(
        photo = com.mucephei.app.data.model.MediaItem(type = com.mucephei.app.data.model.MediaItemType.PHOTO, uri = ""),
        onPhotoClick = {}
    )
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun VideoTilePreview() {
    VideoTile(
        video = com.mucephei.app.data.model.MediaItem(type = com.mucephei.app.data.model.MediaItemType.PHOTO, uri = ""),
        onVideoClick = {}
    )
}

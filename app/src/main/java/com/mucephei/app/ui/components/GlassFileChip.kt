package com.mucephei.app.ui.components

import android.text.format.Formatter
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Slideshow
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mucephei.app.data.model.MediaItem
import com.mucephei.app.theme.HandwritingTypography
import com.mucephei.app.theme.glassPill
import java.util.Locale

private fun fileGlyph(item: MediaItem): ImageVector {
    val name = (item.metadata.fileName ?: item.metadata.title ?: "").lowercase(Locale.ROOT)
    val mime = (item.metadata.mimeType ?: "").lowercase(Locale.ROOT)
    return when {
        mime.contains("pdf") || name.endsWith(".pdf") -> Icons.Rounded.PictureAsPdf
        mime.contains("zip") || mime.contains("compressed") || name.endsWith(".zip") || name.endsWith(".rar") || name.endsWith(".7z") -> Icons.Rounded.FolderZip
        mime.contains("sheet") || mime.contains("excel") || mime.contains("csv") || name.endsWith(".xlsx") || name.endsWith(".xls") || name.endsWith(".csv") -> Icons.Rounded.TableChart
        mime.contains("presentation") || mime.contains("powerpoint") || name.endsWith(".pptx") || name.endsWith(".ppt") -> Icons.Rounded.Slideshow
        mime.startsWith("text/") || mime.contains("word") || name.endsWith(".docx") || name.endsWith(".doc") || name.endsWith(".txt") || name.endsWith(".md") -> Icons.Rounded.Description
        else -> Icons.Rounded.InsertDriveFile
    }
}

/**
 * A file attached to a note, drawn as a frosted glass chip: a tinted file-type badge, the file name
 * and a "TYPE · size" line. Pass [onMore] (note details) to show an options button; a long press
 * triggers [onLongClick] where given. [compact] is the smaller version used on Capsule cards.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GlassFileChip(
    item: MediaItem,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    onMore: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val name = item.metadata.fileName ?: item.metadata.title ?: "Document File"
    val ext = name.substringAfterLast('.', "").uppercase(Locale.ROOT).take(5)
    val size = item.metadata.fileSize?.takeIf { it > 0 }?.let { Formatter.formatShortFileSize(context, it) }
    val subtitle = listOfNotNull(ext.takeIf { it.isNotBlank() }, size).joinToString(" \u00B7 ")

    val radius = if (compact) 14.dp else 18.dp
    val shape = RoundedCornerShape(radius)
    val badge = if (compact) 30.dp else 40.dp

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .glassPill(cornerRadius = radius, emphasis = 0.45f, tint = accent)
            .clip(shape)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = if (compact) 8.dp else 10.dp, vertical = if (compact) 6.dp else 8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(badge)
                .clip(RoundedCornerShape(if (compact) 9.dp else 12.dp))
                .background(accent.copy(alpha = 0.18f))
                .border(1.dp, accent.copy(alpha = 0.40f), RoundedCornerShape(if (compact) 9.dp else 12.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = fileGlyph(item),
                contentDescription = "Document",
                tint = accent,
                modifier = Modifier.size(if (compact) 17.dp else 22.dp)
            )
        }
        Spacer(modifier = Modifier.width(if (compact) 8.dp else 12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = name,
                style = if (compact) HandwritingTypography.labelMedium else HandwritingTypography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    style = HandwritingTypography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                    maxLines = 1
                )
            }
        }
        if (onMore != null) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .clickable(onClick = onMore),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.MoreVert,
                    contentDescription = "Options",
                    tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f),
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun GlassFileChipPreview() {
    GlassFileChip(
        item = com.mucephei.app.data.model.MediaItem(type = com.mucephei.app.data.model.MediaItemType.PHOTO, uri = ""),
        accent = androidx.compose.ui.graphics.Color(0xFFE8A25C),
        onClick = {}
    )
}

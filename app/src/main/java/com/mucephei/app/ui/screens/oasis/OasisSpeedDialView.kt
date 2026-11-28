package com.mucephei.app.ui.screens.oasis

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.border
import com.mucephei.app.ui.components.glassAccent
import com.mucephei.app.theme.glassPill
import com.mucephei.app.theme.glassCard
import com.mucephei.app.theme.LocalGlassTheme
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.School
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.mucephei.app.theme.HandwritingTypography

@Composable
fun OasisSpeedDialView(
    onEntryClick: (SpeedDialItem) -> Unit,
    onAddEntryClick: () -> Unit = {},
    onDeleteEntryClick: ((SpeedDialItem) -> Unit)? = null,
    modifier: Modifier = Modifier,
    entries: List<SpeedDialItem> = academicSpeedDialEntries
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Box(modifier = Modifier.fillMaxWidth().speedDialPane(24.dp, 0.7f)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = glassAccent().copy(alpha = 0.22f),
                    modifier = Modifier.size(48.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.School,
                            contentDescription = null,
                            tint = glassAccent(),
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Oasis Speed Dial",
                        style = HandwritingTypography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Curated scholarly repositories and custom speed dials.",
                        style = HandwritingTypography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f)
                    )
                }
                IconButton(
                    onClick = onAddEntryClick,
                    modifier = Modifier
                        .size(40.dp)
                        .glassPill(cornerRadius = 20.dp, emphasis = 0.45f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = "Add Speed Dial",
                        tint = glassAccent()
                    )
                }
            }
        }

        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 1200.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            userScrollEnabled = false
        ) {
            items(entries) { entry ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .speedDialPane(20.dp, 0.4f)
                        .clip(RoundedCornerShape(20.dp))
                        .clickable { onEntryClick(entry) }
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
                                modifier = Modifier.size(28.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    val faviconUrl = getFaviconUrl(entry.url, entry.faviconUrl)
                                    if (faviconUrl.isNotBlank()) {
                                        AsyncImage(
                                            model = faviconUrl,
                                            contentDescription = entry.title,
                                            modifier = Modifier
                                                .size(20.dp)
                                                .clip(RoundedCornerShape(4.dp)),
                                            contentScale = ContentScale.Fit,
                                            error = rememberVectorPainter(Icons.AutoMirrored.Rounded.MenuBook),
                                            placeholder = rememberVectorPainter(Icons.AutoMirrored.Rounded.MenuBook)
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.MenuBook,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                            Text(
                                text = entry.title,
                                style = HandwritingTypography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (onDeleteEntryClick != null) {
                                IconButton(
                                    onClick = { onDeleteEntryClick(entry) },
                                    modifier = Modifier.size(20.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Remove",
                                        tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }
                        Text(
                            text = entry.subtitle.ifBlank { entry.url },
                            style = HandwritingTypography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .speedDialPane(20.dp, 0.8f, tint = glassAccent())
                        .clip(RoundedCornerShape(20.dp))
                        .clickable { onAddEntryClick() }
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f),
                                modifier = Modifier.size(28.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.Add,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            Text(
                                text = "Add Speed Dial",
                                style = HandwritingTypography.titleMedium,
                                color = glassAccent(),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = "Add custom webpage or link",
                            style = HandwritingTypography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

/** Glass pane for speed dial tiles; a flat tonal pane when Glassify is off. */
@Composable
private fun Modifier.speedDialPane(corner: androidx.compose.ui.unit.Dp, emphasis: Float, tint: androidx.compose.ui.graphics.Color? = null): Modifier {
    val glass = LocalGlassTheme.current
    return if (glass.enabled) {
        this.glassCard(cornerRadius = corner, emphasis = emphasis, tint = tint)
    } else {
        this
            .clip(RoundedCornerShape(corner))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f), RoundedCornerShape(corner))
    }
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun OasisSpeedDialViewPreview() {
    OasisSpeedDialView(onEntryClick = {})
}


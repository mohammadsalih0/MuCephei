package com.mucephei.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mucephei.app.data.model.MediaItemType
import com.mucephei.app.data.model.Note
import com.mucephei.app.theme.HandwritingTypography
import com.mucephei.app.theme.LocalGlassTheme
import com.mucephei.app.theme.glassCard

/** A folder is just a name stored on its notes; this groups them for display. */
data class FolderGroup(val name: String, val notes: List<Note>)

fun buildFolderGroups(notes: List<Note>): List<FolderGroup> =
    notes.filter { !it.folder.isNullOrBlank() }
        .groupBy { it.folder!!.trim().lowercase() }
        .map { (_, list) -> FolderGroup(list.first().folder!!.trim(), list) }
        .sortedBy { it.name.lowercase() }

/** Stacked glass card that represents a folder in the feed (Mockup 2, first screen). */
@Composable
fun FolderStackCard(
    group: FolderGroup,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val glass = LocalGlassTheme.current
    val scheme = MaterialTheme.colorScheme
    val corner = if (glass.enabled) glass.cardCornerRadius else 16.dp
    val shape = RoundedCornerShape(corner)
    val layerColor = if (glass.enabled) {
        Color.White.copy(alpha = if (glass.isDarkGlass) 0.07f else 0.30f)
    } else {
        scheme.surfaceVariant.copy(alpha = 0.55f)
    }
    val layerBorder = scheme.primary.copy(alpha = 0.25f)

    Box(modifier = modifier.fillMaxWidth().padding(bottom = 18.dp)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .drawBehind {
                    val c = corner.toPx()
                    for (i in 2 downTo 1) {
                        val inset = 9.dp.toPx() * i
                        val drop = 8.dp.toPx() * i
                        val topLeft = Offset(inset, drop)
                        val layerSize = Size(size.width - inset * 2f, size.height)
                        drawRoundRect(color = layerColor, topLeft = topLeft, size = layerSize, cornerRadius = CornerRadius(c))
                        drawRoundRect(
                            color = layerBorder,
                            topLeft = topLeft,
                            size = layerSize,
                            cornerRadius = CornerRadius(c),
                            style = Stroke(width = 1.dp.toPx())
                        )
                    }
                }
                .then(
                    if (glass.enabled) {
                        Modifier.glassCard(cornerRadius = corner, emphasis = 1.2f)
                    } else {
                        Modifier
                            .background(scheme.surfaceVariant.copy(alpha = 0.85f), shape)
                            .border(1.dp, scheme.primary.copy(alpha = 0.3f), shape)
                    }
                )
                .clip(shape)
                .clickable(onClick = onClick)
                .padding(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.Folder,
                    contentDescription = null,
                    tint = scheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = group.name,
                    style = HandwritingTypography.titleMedium,
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = if (group.notes.size == 1) "1 note" else "${group.notes.size} notes",
                    style = HandwritingTypography.labelSmall,
                    color = scheme.onSurface.copy(alpha = 0.6f)
                )
            }
            val previews = group.notes.take(2)
            if (previews.isNotEmpty()) {
                Spacer(modifier = Modifier.size(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    previews.forEach { n ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(scheme.onSurface.copy(alpha = 0.07f))
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = n.title.ifBlank { "Untitled" },
                                style = HandwritingTypography.bodyMedium,
                                color = scheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            val icon = when {
                                n.media.any { it.type == MediaItemType.DOCUMENT } -> Icons.Rounded.Description
                                n.media.any { it.type == MediaItemType.PHOTO } -> Icons.Rounded.Image
                                else -> null
                            }
                            if (icon != null) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = null,
                                    tint = scheme.onSurface.copy(alpha = 0.6f),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Small tag pills for feed cards. */
@Composable
fun TagChipsRow(
    tags: List<String>,
    accent: Color,
    onTagClick: ((String) -> Unit)?,
    modifier: Modifier = Modifier,
    maxVisible: Int = 3
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
    ) {
        tags.take(maxVisible).forEach { tag ->
            Text(
                text = tag,
                style = HandwritingTypography.labelSmall,
                color = accent,
                maxLines = 1,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(accent.copy(alpha = 0.16f))
                    .then(if (onTagClick != null) Modifier.clickable { onTagClick(tag) } else Modifier)
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            )
        }
        if (tags.size > maxVisible) {
            Text(
                text = "+${tags.size - maxVisible}",
                style = HandwritingTypography.labelSmall,
                color = accent.copy(alpha = 0.7f)
            )
        }
    }
}

/** Detail screen row: current folder chip, removable tags and an "add tag" chip. */
@Composable
fun TagEditorRow(
    tags: List<String>,
    folder: String?,
    accent: Color,
    onRemoveTag: (String) -> Unit,
    onAddTag: () -> Unit,
    onFolderClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .blockCapsuleSwipe()
            .horizontalScroll(rememberScrollState())
    ) {
        if (!folder.isNullOrBlank()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(accent.copy(alpha = 0.22f))
                    .clickable(onClick = onFolderClick)
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            ) {
                Icon(Icons.Rounded.Folder, contentDescription = null, tint = accent, modifier = Modifier.size(14.dp))
                Spacer(modifier = Modifier.width(5.dp))
                Text(folder, style = HandwritingTypography.labelMedium, color = accent, maxLines = 1)
            }
        }
        tags.forEach { tag ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(accent.copy(alpha = 0.14f))
                    .padding(start = 10.dp, end = 4.dp, top = 3.dp, bottom = 3.dp)
            ) {
                Text(tag, style = HandwritingTypography.labelMedium, color = accent, maxLines = 1)
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .clickable { onRemoveTag(tag) },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "Remove tag $tag", tint = accent, modifier = Modifier.size(12.dp))
                }
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .clip(RoundedCornerShape(14.dp))
                .border(1.dp, accent.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
                .clickable(onClick = onAddTag)
                .padding(horizontal = 10.dp, vertical = 5.dp)
        ) {
            Icon(Icons.Rounded.Add, contentDescription = null, tint = accent, modifier = Modifier.size(14.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text("Tag", style = HandwritingTypography.labelMedium, color = accent)
        }
        if (folder.isNullOrBlank()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .border(1.dp, accent.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
                    .clickable(onClick = onFolderClick)
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            ) {
                Icon(Icons.Rounded.Folder, contentDescription = null, tint = accent, modifier = Modifier.size(14.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Folder", style = HandwritingTypography.labelMedium, color = accent)
            }
        }
    }
}

@Composable
fun TextInputDialog(
    title: String,
    label: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
    initial: String = "",
    confirmLabel: String = "Save"
) {
    var text by remember { mutableStateOf(initial) }
    GlassDialog(
        title = title,
        onDismiss = onDismiss,
        footer = {
            GlassButton(text = "Cancel", onClick = onDismiss, modifier = Modifier.weight(1f))
            GlassButton(
                text = confirmLabel,
                onClick = { if (text.isNotBlank()) onConfirm(text.trim()) },
                modifier = Modifier.weight(1f),
                filled = true,
                enabled = text.isNotBlank()
            )
        }
    ) {
        GlassTextField(value = text, onValueChange = { text = it }, label = label)
    }
}

/** Pick an existing folder, create a new one, or remove the note(s) from their folder. */
@Composable
fun MoveToFolderDialog(
    folders: List<String>,
    currentFolder: String?,
    onSelect: (String?) -> Unit,
    onDismiss: () -> Unit
) {
    var creating by remember { mutableStateOf(false) }
    if (creating) {
        TextInputDialog(
            title = "New folder",
            label = "Folder name",
            confirmLabel = "Create",
            onConfirm = { name ->
                // Reuse the existing spelling if a folder with this name already exists.
                onSelect(folders.firstOrNull { it.equals(name, ignoreCase = true) } ?: name)
            },
            onDismiss = { creating = false }
        )
        return
    }
    GlassDialog(
        title = "Move to folder",
        icon = Icons.Rounded.Folder,
        onDismiss = onDismiss,
        footer = {
            GlassButton(text = "Cancel", onClick = onDismiss, modifier = Modifier.weight(1f))
        }
    ) {
        folders.forEach { name ->
            FolderPickRow(
                label = name,
                selected = currentFolder.equals(name, ignoreCase = true),
                onClick = { onSelect(name) }
            )
        }
        if (!currentFolder.isNullOrBlank()) {
            FolderPickRow(label = "Remove from folder", selected = false, onClick = { onSelect(null) })
        }
        FolderPickRow(label = "New folder\u2026", selected = false, onClick = { creating = true })
    }
}

@Composable
private fun FolderPickRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 12.dp)
    ) {
        Icon(Icons.Rounded.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        Spacer(modifier = Modifier.width(12.dp))
        Text(label, style = HandwritingTypography.bodyLarge, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
        if (selected) {
            Icon(Icons.Rounded.Check, contentDescription = "Current folder", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
        }
    }
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun FolderStackCardPreview() {
    FolderStackCard(
        group = FolderGroup(name = "Personal", notes = emptyList()),
        onClick = {}
    )
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun TagChipsRowPreview() {
    TagChipsRow(
        tags = listOf("Work", "Ideas"),
        accent = Color.Cyan,
        onTagClick = {}
    )
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun TagEditorRowPreview() {
    TagEditorRow(
        tags = listOf("Work"),
        folder = "Personal",
        accent = Color.Cyan,
        onRemoveTag = {},
        onAddTag = {},
        onFolderClick = {}
    )
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun TextInputDialogPreview() {
    TextInputDialog(
        title = "Title",
        label = "Label",
        onConfirm = {},
        onDismiss = {}
    )
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun MoveToFolderDialogPreview() {
    MoveToFolderDialog(
        folders = listOf("Work", "Personal"),
        currentFolder = "Work",
        onSelect = {},
        onDismiss = {}
    )
}


@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun FolderPickRowPreview() {
    FolderPickRow(
        label = "Preview",
        selected = true,
        onClick = {}
    )
}

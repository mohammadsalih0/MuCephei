package com.mucephei.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.NoteAdd
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.PostAdd
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mucephei.app.theme.HandwritingTypography
import com.mucephei.app.theme.LocalGlassTheme
import com.mucephei.app.theme.glassCard
import com.mucephei.app.theme.glassPill

@Composable
fun TextSelectionToolbar(
    visible: Boolean,
    selectedText: String,
    onDismiss: () -> Unit,
    onSummarizeWithHaven: () -> Unit,
    onAnalyzeWithHaven: () -> Unit,
    onDefineWithHaven: () -> Unit,
    onAddToNewNote: () -> Unit,
    onAppendToLastNote: () -> Unit,
    onSearchWithOasis: () -> Unit,
    modifier: Modifier = Modifier,
    onAskAi: () -> Unit = {},
    disabledForever: Boolean = false,
    orientation: String = "HORIZONTAL",
    transparency: Float = 0.95f,
    sizePreset: String = "MEDIUM",
    functionOrder: List<String> = listOf("ask_ai", "new_note", "append_note", "summarize", "analyze", "define", "search_oasis"),
    disabledFunctions: Set<String> = emptySet(),
    noAutoPopupAtAll: Boolean = false
) {
    if (disabledForever || noAutoPopupAtAll) return
    val effectiveVisible = visible && selectedText.isNotBlank()

    val cornerRadius = when (sizePreset) {
        "SMALL" -> 20.dp
        "LARGE" -> 32.dp
        else -> 26.dp
    }
    val paddingHorizontal = when (sizePreset) {
        "SMALL" -> 10.dp
        "LARGE" -> 18.dp
        else -> 14.dp
    }
    val paddingVertical = when (sizePreset) {
        "SMALL" -> 6.dp
        "LARGE" -> 14.dp
        else -> 10.dp
    }
    val textSize = when (sizePreset) {
        "SMALL" -> HandwritingTypography.labelSmall
        "LARGE" -> HandwritingTypography.labelLarge
        else -> HandwritingTypography.labelMedium
    }
    val iconSize = when (sizePreset) {
        "SMALL" -> 14.dp
        "LARGE" -> 20.dp
        else -> 16.dp
    }
    val spacing = when (sizePreset) {
        "SMALL" -> 6.dp
        "LARGE" -> 10.dp
        else -> 8.dp
    }

    AnimatedVisibility(
        visible = effectiveVisible,
        enter = fadeIn() + slideInVertically { -it / 2 },
        exit = fadeOut() + slideOutVertically { -it / 2 },
        modifier = modifier
    ) {
        ToolbarContainer(
            cornerRadius = cornerRadius,
            transparency = transparency,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = paddingHorizontal, vertical = paddingVertical)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = toolbarAccent(0),
                        modifier = Modifier.size(iconSize)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Actions",
                        style = textSize,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onDismiss),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close Toolbar",
                            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                val orderedActions = functionOrder.filter { it !in disabledFunctions }

                if (orientation == "VERTICAL") {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(spacing)
                    ) {
                        orderedActions.forEach { key ->
                            Box(modifier = Modifier.fillMaxWidth()) {
                                ActionPillByKey(
                                    key = key,
                                    textSize = textSize,
                                    iconSize = iconSize,
                                    onSummarize = onSummarizeWithHaven,
                                    onAnalyze = onAnalyzeWithHaven,
                                    onDefine = onDefineWithHaven,
                                    onNewNote = onAddToNewNote,
                                    onAppendNote = onAppendToLastNote,
                                    onAskAi = onAskAi,
                                    onSearchOasis = onSearchWithOasis
                                )
                            }
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(spacing),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        orderedActions.forEach { key ->
                            ActionPillByKey(
                                key = key,
                                textSize = textSize,
                                iconSize = iconSize,
                                onSummarize = onSummarizeWithHaven,
                                onAnalyze = onAnalyzeWithHaven,
                                onDefine = onDefineWithHaven,
                                onNewNote = onAddToNewNote,
                                onAppendNote = onAppendToLastNote,
                                onAskAi = onAskAi,
                                onSearchOasis = onSearchWithOasis
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Accent colours for the three action groups. They follow the glow colours (wallpaper-derived when set). */
@Composable
private fun toolbarAccent(group: Int): Color {
    val glass = LocalGlassTheme.current
    val scheme = MaterialTheme.colorScheme
    val a = if (glass.enabled) glass.glowColor else scheme.primary
    val b = if (glass.enabled) glass.glowSecondaryColor else scheme.secondary
    return when (group) {
        0 -> a
        1 -> b
        else -> lerp(a, b, 0.5f)
    }
}

@Composable
private fun ToolbarContainer(
    cornerRadius: Dp,
    transparency: Float,
    modifier: Modifier,
    content: @Composable () -> Unit
) {
    val glass = LocalGlassTheme.current
    val shape = RoundedCornerShape(cornerRadius)
    if (glass.enabled) {
        // "Toolbar Transparency" setting still applies: higher opacity adds a solid backing.
        val backing = MaterialTheme.colorScheme.surface.copy(alpha = ((transparency - 0.5f) * 1.6f).coerceIn(0f, 0.9f))
        Box(
            modifier = modifier
                .background(backing, shape)
                .glassCard(cornerRadius = cornerRadius, emphasis = 0.8f)
                .clip(shape)
        ) { content() }
    } else {
        Surface(
            shape = shape,
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = transparency),
            tonalElevation = 8.dp,
            shadowElevation = 10.dp,
            modifier = modifier.border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f), shape)
        ) { content() }
    }
}

@Composable
private fun ToolbarPill(
    label: String,
    icon: ImageVector,
    tint: Color,
    textSize: TextStyle,
    iconSize: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val glass = LocalGlassTheme.current
    val shape = RoundedCornerShape(22.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .then(
                if (glass.enabled) Modifier.glassPill(cornerRadius = 22.dp, emphasis = 0.55f, tint = tint)
                else Modifier.background(tint.copy(alpha = 0.18f), shape)
            )
            .clip(shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.Center
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = tint, modifier = Modifier.size(iconSize))
        Spacer(modifier = Modifier.width(7.dp))
        Text(
            text = label,
            style = textSize,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ActionPillByKey(
    key: String,
    textSize: TextStyle,
    iconSize: Dp,
    onSummarize: () -> Unit,
    onAnalyze: () -> Unit,
    onDefine: () -> Unit,
    onNewNote: () -> Unit,
    onAppendNote: () -> Unit,
    onAskAi: () -> Unit,
    onSearchOasis: () -> Unit
) {
    when (key) {
        "ask_ai" -> ToolbarPill("Ask AI", AppIcons.Sparkles, toolbarAccent(0), textSize, iconSize, onAskAi)
        "summarize" -> ToolbarPill("Haven: Summarize", Icons.Rounded.AutoAwesome, toolbarAccent(0), textSize, iconSize, onSummarize)
        "analyze" -> ToolbarPill("Haven: Analyze", Icons.Rounded.Psychology, toolbarAccent(0), textSize, iconSize, onAnalyze)
        "define" -> ToolbarPill("Haven: Define", Icons.AutoMirrored.Rounded.MenuBook, toolbarAccent(0), textSize, iconSize, onDefine)
        "new_note" -> ToolbarPill("New Note", Icons.Rounded.Add, toolbarAccent(1), textSize, iconSize, onNewNote)
        "append_note" -> ToolbarPill("Append to Note", Icons.Rounded.PostAdd, toolbarAccent(1), textSize, iconSize, onAppendNote)
        "search_oasis" -> ToolbarPill("Search Oasis", Icons.Rounded.Search, toolbarAccent(2), textSize, iconSize, onSearchOasis)
    }
}

@Composable
fun ImageSelectionToolbar(
    visible: Boolean,
    imageUrl: String,
    onDismiss: () -> Unit,
    onSendToCapsule: () -> Unit,
    onSetAsWallpaper: () -> Unit,
    modifier: Modifier = Modifier,
    onCopyImage: (() -> Unit)? = null,
    onDownload: (() -> Unit)? = null,
    onAppendToNote: (() -> Unit)? = null
) {
    AnimatedVisibility(
        visible = visible && imageUrl.isNotBlank(),
        enter = fadeIn() + slideInVertically { -it / 2 },
        exit = fadeOut() + slideOutVertically { -it / 2 },
        modifier = modifier
    ) {
        ToolbarContainer(
            cornerRadius = 26.dp,
            transparency = 0.95f,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Image Actions",
                        style = HandwritingTypography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
                        maxLines = 1,
                        modifier = Modifier.weight(1f)
                    )
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onDismiss),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close Toolbar",
                            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Equal-width pills in pairs, so no label is ever cut: Download first, then the options that put the
                // image in Capsule, then the wallpaper.
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    if (onDownload != null) {
                        ToolbarPill(
                            label = "Download",
                            icon = Icons.Rounded.Download,
                            tint = toolbarAccent(2),
                            textSize = HandwritingTypography.labelMedium,
                            iconSize = 16.dp,
                            onClick = onDownload,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (onCopyImage != null) {
                        ToolbarPill(
                            label = "Copy",
                            icon = Icons.Rounded.ContentCopy,
                            tint = toolbarAccent(2),
                            textSize = HandwritingTypography.labelMedium,
                            iconSize = 16.dp,
                            onClick = onCopyImage,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    ToolbarPill(
                        label = "Send to Capsule",
                        icon = Icons.AutoMirrored.Rounded.NoteAdd,
                        tint = toolbarAccent(0),
                        textSize = HandwritingTypography.labelMedium,
                        iconSize = 16.dp,
                        onClick = onSendToCapsule,
                        modifier = Modifier.weight(1f)
                    )
                    if (onAppendToNote != null) {
                        ToolbarPill(
                            label = "Append to Note",
                            icon = Icons.Rounded.PostAdd,
                            tint = toolbarAccent(1),
                            textSize = HandwritingTypography.labelMedium,
                            iconSize = 16.dp,
                            onClick = onAppendToNote,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                ToolbarPill(
                    label = "Set as Wallpaper",
                    icon = Icons.Rounded.Wallpaper,
                    tint = toolbarAccent(1),
                    textSize = HandwritingTypography.labelMedium,
                    iconSize = 16.dp,
                    onClick = onSetAsWallpaper,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun ImageSelectionToolbarPreview() {
    ImageSelectionToolbar(
        visible = true,
        imageUrl = "url",
        onDismiss = {},
        onSendToCapsule = {},
        onSetAsWallpaper = {}
    )
}


@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun TextSelectionToolbarPreview() {
    TextSelectionToolbar(
        visible = true,
        selectedText = "Preview",
        onDismiss = {},
        onSummarizeWithHaven = {},
        onAnalyzeWithHaven = {},
        onDefineWithHaven = {},
        onAddToNewNote = {},
        onAppendToLastNote = {},
        onSearchWithOasis = {}
    )
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun ToolbarContainerPreview() {
    ToolbarContainer(
        cornerRadius = androidx.compose.ui.unit.Dp(16f),
        transparency = 0.5f,
        modifier = androidx.compose.ui.Modifier,
        content = {}
    )
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun ToolbarPillPreview() {
    ToolbarPill(
        label = "Preview",
        icon = androidx.compose.material.icons.Icons.Default.Add,
        tint = androidx.compose.ui.graphics.Color(0xFFE8A25C),
        textSize = androidx.compose.ui.text.TextStyle.Default,
        iconSize = androidx.compose.ui.unit.Dp(16f),
        onClick = {}
    )
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun ActionPillByKeyPreview() {
    ActionPillByKey(
        key = "Preview",
        textSize = androidx.compose.ui.text.TextStyle.Default,
        iconSize = androidx.compose.ui.unit.Dp(16f),
        onSummarize = {},
        onAnalyze = {},
        onDefine = {},
        onNewNote = {},
        onAppendNote = {},
        onAskAi = {},
        onSearchOasis = {}
    )
}

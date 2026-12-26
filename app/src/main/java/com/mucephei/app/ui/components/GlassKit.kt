package com.mucephei.app.ui.components

import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.view.ViewGroup
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.mucephei.app.theme.HandwritingTypography
import com.mucephei.app.theme.LocalGlassTheme
import com.mucephei.app.theme.glassCard
import com.mucephei.app.theme.glassPill

/**
 * Shared building blocks for every settings-style dialog, so they all look and behave alike:
 *
 *   GlassDialog(title = "...") {
 *       GlassSection("Appearance") {
 *           GlassSwitchRow(...)
 *           GlassSliderRow(...)
 *       }
 *       GlassSection("Backup") { ... }
 *   }
 *
 * Settings that belong together live in one GlassSection card; the Done button is pinned below the
 * scrolling area so it is always reachable.
 */

/** The accent used by every control: the glow colour (wallpaper-derived when a wallpaper is set). */
@Composable
fun glassAccent(): Color {
    val glass = LocalGlassTheme.current
    return if (glass.enabled) glass.glowColor else MaterialTheme.colorScheme.primary
}

@Composable
fun glassAccent2(): Color {
    val glass = LocalGlassTheme.current
    return if (glass.enabled) glass.glowSecondaryColor else MaterialTheme.colorScheme.secondary
}

@Composable
fun GlassDialog(
    title: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    subtitle: String? = null,
    footer: (@Composable RowScope.() -> Unit)? = null,
    scrollable: Boolean = true,
    /** Sits at the bottom of the screen, within thumb reach, instead of floating in the middle. */
    anchorBottom: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    val context = LocalContext.current
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        com.mucephei.app.util.HideStatusBarInDialog()
        val view = LocalView.current
        val blurSupported = remember {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                context.getSystemService(WindowManager::class.java)?.isCrossWindowBlurEnabled == true
        }
        SideEffect {
            (view.parent as? DialogWindowProvider)?.window?.let { w ->
                w.setBackgroundDrawable(ColorDrawable(android.graphics.Color.TRANSPARENT))
                w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                if (blurSupported && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    w.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                    val lp = w.attributes
                    lp.blurBehindRadius = 36
                    w.attributes = lp
                }
                w.setDimAmount(if (blurSupported) 0.45f else 0.62f)
            }
        }

        val accent = glassAccent()
        val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
        // Solid-ish backing keeps text legible over a busy page while the glass rim and glow
        // do the "glass" talking.
        val backing = if (blurSupported) {
            if (dark) Color(0xFF0D0A14).copy(alpha = 0.80f) else Color.White.copy(alpha = 0.82f)
        } else {
            // No window blur on this device: opacity alone has to keep the text behind from competing.
            if (dark) Color(0xFF0D0A14).copy(alpha = 0.93f) else Color.White.copy(alpha = 0.94f)
        }

        BoxWithConstraints(
            modifier = (if (anchorBottom) Modifier.fillMaxSize().navigationBarsPadding() else Modifier.fillMaxWidth())
                .padding(horizontal = 14.dp, vertical = if (anchorBottom) 10.dp else 36.dp),
            contentAlignment = if (anchorBottom) Alignment.BottomCenter else Alignment.Center
        ) {
            val shape = RoundedCornerShape(30.dp)
            Column(
                modifier = modifier
                    .fillMaxWidth()
                    .heightIn(max = if (anchorBottom) maxHeight * 0.76f else maxHeight)
                    .background(backing, shape)
                    .glassCard(cornerRadius = 30.dp, emphasis = 1.1f)
                    .clip(shape)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 12.dp, top = 16.dp, bottom = 8.dp)
                ) {
                    if (icon != null) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(accent.copy(alpha = 0.20f))
                                .border(1.dp, accent.copy(alpha = 0.45f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = title,
                            style = HandwritingTypography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1
                        )
                        if (subtitle != null) {
                            Text(
                                text = subtitle,
                                style = HandwritingTypography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                                maxLines = 1
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .glassPill(cornerRadius = 19.dp, emphasis = 0.3f)
                            .clip(CircleShape)
                            .clickable(onClick = onDismiss),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = "Close",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .then(if (scrollable) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    content = content
                )

                if (footer != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        content = footer
                    )
                } else {
                    Spacer(modifier = Modifier.height(10.dp))
                }
            }
        }
    }
}

/**
 * A [GlassSection] that folds away. The header always shows the title and a one-line [summary] of the current
 * choice, so a folded section still tells you what it is set to. [expanded] / [onExpandedChange] let the caller
 * remember the state; leave them out for a section that starts folded and keeps its own state.
 */
@Composable
fun GlassCollapsible(
    title: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    summary: String? = null,
    expanded: Boolean? = null,
    onExpandedChange: ((Boolean) -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val accent = glassAccent()
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val shape = RoundedCornerShape(22.dp)
    var own by remember { mutableStateOf(false) }
    val open = expanded ?: own
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color.White.copy(alpha = if (dark) 0.06f else 0.40f))
            .border(1.dp, Color.White.copy(alpha = if (dark) 0.12f else 0.55f), shape)
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clickable {
                    if (expanded == null) own = !own
                    onExpandedChange?.invoke(!open)
                }
                .padding(vertical = 8.dp)
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title.uppercase(), style = HandwritingTypography.labelLarge, color = accent, maxLines = 1)
                if (!summary.isNullOrBlank() && !open) {
                    Text(
                        text = summary,
                        style = HandwritingTypography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                        maxLines = 1
                    )
                }
            }
            Icon(
                imageVector = if (open) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                contentDescription = if (open) "Collapse" else "Expand",
                tint = accent
            )
        }
        if (open) {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(bottom = 10.dp)
            ) { content() }
        }
    }
}

/** A titled card that groups related settings. */
@Composable
fun GlassSection(
    title: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    description: String? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val accent = glassAccent()
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val shape = RoundedCornerShape(22.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color.White.copy(alpha = if (dark) 0.06f else 0.40f))
            .border(1.dp, Color.White.copy(alpha = if (dark) 0.12f else 0.55f), shape)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (icon != null) {
                    Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text(
                    text = title.uppercase(),
                    style = HandwritingTypography.labelLarge,
                    color = accent,
                    maxLines = 1
                )
            }
            if (description != null) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = description,
                    style = HandwritingTypography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                )
            }
        }
        content()
    }
}

@Composable
fun GlassSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null
) {
    val accent = glassAccent()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 2.dp)
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = accent.copy(alpha = 0.9f), modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.width(12.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = HandwritingTypography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = HandwritingTypography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.62f)
                )
            }
        }
        Spacer(modifier = Modifier.width(10.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = accent.copy(alpha = 0.75f),
                checkedBorderColor = accent,
                uncheckedThumbColor = Color.White.copy(alpha = 0.85f),
                uncheckedTrackColor = Color.White.copy(alpha = 0.14f),
                uncheckedBorderColor = Color.White.copy(alpha = 0.35f)
            )
        )
    }
}

@Composable
fun GlassSliderRow(
    label: String,
    valueText: String,
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    modifier: Modifier = Modifier,
    hint: String? = null
) {
    val accent = glassAccent()
    Column(modifier = modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                label,
                style = HandwritingTypography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            Text(
                valueText,
                style = HandwritingTypography.labelLarge,
                color = accent,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(accent.copy(alpha = 0.16f))
                    .padding(horizontal = 10.dp, vertical = 3.dp)
            )
        }
        if (hint != null) {
            Text(
                hint,
                style = HandwritingTypography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.58f)
            )
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            colors = SliderDefaults.colors(
                thumbColor = Color.White,
                activeTrackColor = accent,
                inactiveTrackColor = Color.White.copy(alpha = 0.20f)
            )
        )
    }
}

/** Pill-shaped single choice control. */
@Composable
fun GlassSegmented(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = glassAccent()
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color.White.copy(alpha = if (dark) 0.07f else 0.35f))
            .border(1.dp, Color.White.copy(alpha = if (dark) 0.14f else 0.5f), shape)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        options.forEachIndexed { i, label ->
            val selected = i == selectedIndex
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (selected) accent.copy(alpha = 0.85f) else Color.Transparent)
                    .clickable { onSelect(i) }
                    .padding(vertical = 9.dp)
            ) {
                Text(
                    label,
                    style = HandwritingTypography.labelLarge,
                    color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f),
                    maxLines = 1
                )
            }
        }
    }
}

/** Glass button. [filled] = the primary action (accent fill); otherwise a quiet glass pill. */
@Composable
fun GlassButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    filled: Boolean = false,
    tint: Color? = null,
    enabled: Boolean = true
) {
    val accent = tint ?: glassAccent()
    val shape = RoundedCornerShape(18.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = modifier
            .then(
                if (filled) {
                    Modifier
                        .background(accent.copy(alpha = if (enabled) 0.88f else 0.35f), shape)
                        .border(1.dp, Color.White.copy(alpha = 0.35f), shape)
                } else {
                    Modifier.glassPill(cornerRadius = 18.dp, emphasis = 0.45f, tint = accent)
                }
            )
            .clip(shape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        if (icon != null) {
            Icon(
                icon,
                contentDescription = null,
                tint = if (filled) Color.White else accent,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
        }
        Text(
            text = text,
            style = HandwritingTypography.titleSmall,
            color = if (filled) Color.White else MaterialTheme.colorScheme.onSurface,
            maxLines = 1
        )
    }
}

/** Small label + value capsule, e.g. "Mesh: DISCONNECTED". */
@Composable
fun GlassStatusChip(
    label: String,
    value: String,
    active: Boolean,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null
) {
    val good = Color(0xFF5CE0A0)
    val idle = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
    val tint = if (active) good else idle
    val shape = RoundedCornerShape(16.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .clip(shape)
            .background(tint.copy(alpha = 0.12f))
            .border(1.dp, tint.copy(alpha = 0.35f), shape)
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
        }
        Column {
            Text(label, style = HandwritingTypography.labelSmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f))
            Text(value, style = HandwritingTypography.labelLarge, color = tint, maxLines = 1)
        }
    }
}

/** Selectable tile used for preset pickers (preview colour dot + name). */
@Composable
fun GlassChoiceTile(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    leading: @Composable (() -> Unit)? = null
) {
    val accent = glassAccent()
    val shape = RoundedCornerShape(16.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .clip(shape)
            .background(if (selected) accent.copy(alpha = 0.20f) else Color.White.copy(alpha = 0.07f))
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) accent else Color.White.copy(alpha = 0.16f),
                shape = shape
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp)
    ) {
        if (leading != null) {
            leading()
            Spacer(modifier = Modifier.width(10.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                title,
                style = HandwritingTypography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2
            )
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = HandwritingTypography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.62f)
                )
            }
        }
    }
}

/** Small selectable pill for option groups (wrap several in a FlowRow). */
@Composable
fun GlassChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = glassAccent()
    val shape = RoundedCornerShape(14.dp)
    Text(
        text = text,
        style = HandwritingTypography.labelLarge,
        color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
        maxLines = 1,
        modifier = modifier
            .clip(shape)
            .background(if (selected) accent.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.08f))
            .border(1.dp, if (selected) accent else Color.White.copy(alpha = 0.18f), shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp)
    )
}

/** Glass-styled single-line text field used inside settings sections. */
@Composable
fun GlassTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    visualTransformation: androidx.compose.ui.text.input.VisualTransformation =
        androidx.compose.ui.text.input.VisualTransformation.None,
    keyboardType: androidx.compose.ui.text.input.KeyboardType? = null
) {
    val accent = glassAccent()
    androidx.compose.material3.OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, style = HandwritingTypography.bodyMedium) },
        singleLine = singleLine,
        visualTransformation = visualTransformation,
        keyboardOptions = if (keyboardType != null) {
            androidx.compose.foundation.text.KeyboardOptions(keyboardType = keyboardType)
        } else {
            androidx.compose.foundation.text.KeyboardOptions.Default
        },
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
            focusedBorderColor = accent,
            unfocusedBorderColor = Color.White.copy(alpha = 0.28f),
            focusedContainerColor = Color.White.copy(alpha = 0.06f),
            unfocusedContainerColor = Color.White.copy(alpha = 0.04f)
        )
    )
}


/**
 * A glass pane for dialogs that build their own layout. Drop it in place of the Card inside a
 * `Dialog { ... }`: it gives the dialog its rounded glass look, glow and (Android 12+) blur of the
 * app behind it.
 */
@Composable
fun GlassPanel(
    modifier: Modifier = Modifier,
    cornerRadius: androidx.compose.ui.unit.Dp = 28.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    val context = LocalContext.current
    val view = LocalView.current
    val blurSupported = remember {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            context.getSystemService(WindowManager::class.java)?.isCrossWindowBlurEnabled == true
    }
    SideEffect {
        (view.parent as? DialogWindowProvider)?.window?.let { w ->
            if (blurSupported && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                w.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                val lp = w.attributes
                lp.blurBehindRadius = 36
                w.attributes = lp
            }
            w.setDimAmount(if (blurSupported) 0.30f else 0.55f)
        }
    }
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val backing = if (dark) Color(0xFF0D0A14).copy(alpha = 0.64f) else Color.White.copy(alpha = 0.66f)
    val shape = RoundedCornerShape(cornerRadius)
    Column(
        modifier = modifier
            .background(backing, shape)
            .glassCard(cornerRadius = cornerRadius, emphasis = 1.1f)
            .clip(shape),
        content = content
    )
}


/** Blurs the app behind the surrounding Dialog window (Android 12+); call it inside `Dialog { }`. */
@Composable
fun GlassDialogWindow() {
    val context = LocalContext.current
    val view = LocalView.current
    val blurSupported = remember {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            context.getSystemService(WindowManager::class.java)?.isCrossWindowBlurEnabled == true
    }
    SideEffect {
        (view.parent as? DialogWindowProvider)?.window?.let { w ->
            if (blurSupported && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                w.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                val lp = w.attributes
                lp.blurBehindRadius = 36
                w.attributes = lp
            }
        }
    }
}


/** A small glass confirmation dialog: message, Cancel, and a (by default red) confirm button. */
@Composable
fun GlassConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    destructive: Boolean = true
) {
    GlassDialog(
        title = title,
        onDismiss = onDismiss,
        footer = {
            GlassButton(text = "Cancel", onClick = onDismiss, modifier = Modifier.weight(1f))
            GlassButton(
                text = confirmLabel,
                onClick = onConfirm,
                modifier = Modifier.weight(1f),
                filled = true,
                tint = if (destructive) Color(0xFFE5484D) else null
            )
        }
    ) {
        Text(
            text = message,
            style = HandwritingTypography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.88f)
        )
    }
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun GlassDialogPreview() {
    GlassDialog(title = "Dialog", onDismiss = {}) {
        Text("Content")
    }
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun GlassSectionPreview() {
    GlassSection(title = "Section") {
        Text("Content")
    }
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun GlassSwitchRowPreview() {
    GlassSwitchRow(title = "Switch", checked = true, onCheckedChange = {})
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun GlassSliderRowPreview() {
    GlassSliderRow(label = "Slider", valueText = "1", value = 1f, onValueChange = {}, valueRange = 0f..10f)
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun GlassSegmentedPreview() {
    GlassSegmented(options = listOf("A", "B"), selectedIndex = 0, onSelect = {})
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun GlassButtonPreview() {
    GlassButton(text = "Button", onClick = {})
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun GlassStatusChipPreview() {
    GlassStatusChip(label = "Status", value = "Active", active = true)
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun GlassChoiceTilePreview() {
    GlassChoiceTile(title = "Choice", selected = true, onClick = {})
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun GlassChipPreview() {
    GlassChip(text = "Chip", selected = true, onClick = {})
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun GlassTextFieldPreview() {
    GlassTextField(value = "", onValueChange = {}, label = "Field")
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun GlassPanelPreview() {
    GlassPanel {
        Text("Panel")
    }
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun GlassDialogWindowPreview() {
    GlassDialogWindow()
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun GlassConfirmDialogPreview() {
    GlassConfirmDialog(title = "Confirm", message = "Are you sure?", confirmLabel = "Yes", onConfirm = {}, onDismiss = {})
}


@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun GlassCollapsiblePreview() {
    GlassCollapsible(
        title = "Preview",
        content = {}
    )
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun GlassPanelSamplePreview() {
    GlassPanel(
        content = {}
    )
}

package com.mucephei.app.ui.screens

import androidx.compose.ui.graphics.Brush
import com.mucephei.app.ui.components.glassAccent2
import com.mucephei.app.ui.components.glassAccent
import com.mucephei.app.ui.components.GlassChoiceTile
import com.mucephei.app.ui.components.GlassButton
import com.mucephei.app.ui.components.GlassSegmented
import com.mucephei.app.ui.components.GlassSliderRow
import com.mucephei.app.ui.components.GlassSwitchRow
import com.mucephei.app.ui.components.GlassSection
import com.mucephei.app.ui.components.GlassDialog
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.SystemUpdate
import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Environment
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ColorLens
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Opacity
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.draw.rotate
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import coil.compose.AsyncImage
import com.mucephei.app.data.model.NoteTheme
import com.mucephei.app.data.model.ThemePreset
import com.mucephei.app.theme.HandwritingTypography
import com.mucephei.app.theme.PaletteEngine
import com.mucephei.app.theme.ThemePreferences
import com.mucephei.app.theme.sketchyBorder
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream

private data class PresetThemeInfo(
    val preset: ThemePreset,
    val title: String,
    val subtitle: String
)

/** The "Scenic" category: every theme that paints a scene (and the three original colour skies). */
private val PRESET_THEMES = listOf(
    PresetThemeInfo(ThemePreset.DESERT_DAWN, "Desert Dawn", "Peach & lavender"),
    PresetThemeInfo(ThemePreset.WINTER, "Winter", "Igloos under a cold sky"),
    PresetThemeInfo(ThemePreset.TWILIGHT_GRADIENT, "Twilight Gradient", "Violet to orange"),
    PresetThemeInfo(ThemePreset.STARRY_NIGHT, "Starry Night", "Stars & Milky Way"),
    PresetThemeInfo(ThemePreset.SUNRISE, "Sunrise", "Blue sky, white sun, green hills"),
    PresetThemeInfo(ThemePreset.SUNSET, "Sunset", "Crimson sky, black peaks"),
    PresetThemeInfo(ThemePreset.DUSK, "Dusk", "Indigo, mauve and firs"),
    PresetThemeInfo(ThemePreset.BLUE_HOUR, "Blue Hour", "Keyhole Arch at twilight"),
    PresetThemeInfo(ThemePreset.DAYLIGHT, "Daylight", "Lotus pond, dark text"),
    PresetThemeInfo(ThemePreset.NIGHT, "Night", "A calm city and its bridge"),
    PresetThemeInfo(ThemePreset.OASIS, "Oasis", "Blue dusk, dunes, palms and a cottage"),
    PresetThemeInfo(ThemePreset.SPRING, "Spring", "Cherry blossom garden"),
    PresetThemeInfo(ThemePreset.SANDS, "Canyon", "Mesas and razor dunes at golden hour"),
    PresetThemeInfo(ThemePreset.TOWERING_SANDS, "Sands", "A dune towering into the dusk"),
    PresetThemeInfo(ThemePreset.AURORA, "Aurora", "Northern lights"),
    PresetThemeInfo(ThemePreset.FIREFLIES, "Fireflies", "Tall grass, a distant bridge and a lake"),
    PresetThemeInfo(ThemePreset.FARMHOUSE, "Farmhouse", "A quiet morning on a country road"),
    PresetThemeInfo(ThemePreset.USHIRO, "Ushiro", "A spinning top and a hopscotch grid, on old film")
)

/** The "Gradient" category: calm colour themes with no scenery (see theme/GradientThemes.kt). */
private val GRADIENT_THEMES = listOf(
    PresetThemeInfo(ThemePreset.LIQUID_JADE, "Liquid Jade", "Slow green liquid"),
    PresetThemeInfo(ThemePreset.MIDNIGHT_INK, "Midnight Ink", "Ink-blue depths"),
    PresetThemeInfo(ThemePreset.LAVENDER_HAZE, "Lavender Haze", "Violet haze, drifting"),
    PresetThemeInfo(ThemePreset.TIDEPOOL, "Tidepool", "Still water, deep teal"),
    PresetThemeInfo(ThemePreset.ROSE_SMOKE, "Rose Smoke", "Dusty rose in the air"),
    PresetThemeInfo(ThemePreset.HONEY_DUSK, "Honey Dusk", "Warm amber, low light"),
    PresetThemeInfo(ThemePreset.SLATE_MIST, "Slate Mist", "Quiet blue-grey"),
    PresetThemeInfo(ThemePreset.OPAL_DRIFT, "Opal Drift", "Soft colours, like opal"),
    PresetThemeInfo(ThemePreset.PEARL_MILK, "Pearl Milk", "Pale and milky, dark text")
)

/** A tappable category header that folds its theme grid away. */
@Composable
private fun ThemeCategory(
    title: String,
    count: Int,
    expanded: Boolean,
    onToggle: () -> Unit,
    content: @Composable () -> Unit
) {
    val shape = RoundedCornerShape(16.dp)
    val turn by animateFloatAsState(if (expanded) 180f else 0f, label = "themeCategoryChevron")
    val onSurface = MaterialTheme.colorScheme.onSurface
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(Color.White.copy(alpha = 0.07f))
                .clickable(onClick = onToggle)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                style = HandwritingTypography.titleSmall,
                color = onSurface,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = count.toString(),
                style = HandwritingTypography.labelMedium,
                color = onSurface.copy(alpha = 0.6f)
            )
            Icon(
                imageVector = Icons.Rounded.ExpandMore,
                contentDescription = if (expanded) "Collapse $title themes" else "Expand $title themes",
                tint = onSurface.copy(alpha = 0.75f),
                modifier = Modifier
                    .padding(start = 8.dp)
                    .size(22.dp)
                    .rotate(turn)
            )
        }
        AnimatedVisibility(visible = expanded) { content() }
    }
}

/** Two theme tiles per row, each with a swatch of the theme's sky. */
@Composable
private fun PresetGrid(
    items: List<PresetThemeInfo>,
    selected: ThemePreset,
    onSelect: (ThemePreset) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        items.chunked(2).forEach { rowPresets ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(androidx.compose.foundation.layout.IntrinsicSize.Max),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                rowPresets.forEach { item ->
                    GlassChoiceTile(
                        title = item.title,
                        subtitle = item.subtitle,
                        selected = selected == item.preset,
                        onClick = { onSelect(item.preset) },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        leading = {
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(Brush.verticalGradient(PaletteEngine.presetSkyColors(item.preset)))
                                    .border(1.dp, Color.White.copy(alpha = 0.6f), CircleShape)
                            )
                        }
                    )
                }
                if (rowPresets.size == 1) Spacer(modifier = Modifier.weight(1f))
            }
        }
    }
}

/**
 * Settings Studio Dialog:
 * - Light & Dark Glass theme presets with contrast-aware button text
 * - "Glassify All Themes" global toggle switch
 * - Vector artwork transparency & auto-hide
 * - Journal Backup & Restore (Encrypted & Standard)
 */
@Composable
fun CustomThemeDialog(
    currentPreset: ThemePreset = ThemePreset.DESERT_DAWN,
    currentWallpaperUri: String? = null,
    currentBlurRadius: Float = 10f,
    currentWallpaperAlpha: Float = 0.72f,
    currentVectorOpacity: Float = 0.05f,
    isHideVectors: Boolean = false,
    isAutoNightMode: Boolean = false,
    currentFontScale: Float = 1.0f,
    isGlassifyEnabled: Boolean = true,
    onPresetSelected: (ThemePreset) -> Unit,
    onThemeExtracted: (NoteTheme) -> Unit,
    onWallpaperChanged: (String?, Float) -> Unit = { _, _ -> },
    onWallpaperAlphaChanged: (Float) -> Unit = {},
    onVectorOpacityChanged: (Float) -> Unit = {},
    onHideVectorsToggled: (Boolean) -> Unit = {},
    onAutoNightModeToggled: (Boolean) -> Unit = {},
    onFontScaleChanged: (Float) -> Unit = {},
    onGlassifyToggled: (Boolean) -> Unit = {},
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val app = context.applicationContext as com.mucephei.app.MuCepheiApplication
    val backupEngine = app.backupEngine

    var selectedPreset by remember { mutableStateOf(currentPreset) }
    var wallpaperUri by remember { mutableStateOf(currentWallpaperUri) }
    var blurRadius by remember { mutableFloatStateOf(currentBlurRadius) }
    var wallpaperAlpha by remember { mutableFloatStateOf(currentWallpaperAlpha) }
    var vectorOpacity by remember { mutableFloatStateOf(currentVectorOpacity) }
    var hideVectors by remember { mutableStateOf(isHideVectors) }
    var autoNightMode by remember { mutableStateOf(isAutoNightMode) }
    var fontScale by remember { mutableFloatStateOf(currentFontScale) }
    var glassifyEnabled by remember { mutableStateOf(isGlassifyEnabled) }

    var showBackupDialog by remember { mutableStateOf(false) }
    var showLinkDialog by remember { mutableStateOf(false) }

    val primaryBtnContent = if (MaterialTheme.colorScheme.primary.luminance() > 0.5f) Color.Black else Color.White
    val secondaryBtnContent = if (MaterialTheme.colorScheme.secondary.luminance() > 0.5f) Color.Black else Color.White

    var pendingExtractedTheme by remember { mutableStateOf<NoteTheme?>(null) }
    var showExtractionPrompt by remember { mutableStateOf(false) }

    fun copyUriToLocalWallpaperFile(uri: Uri): String? {
        return try {
            val wallpaperDir = File(context.filesDir, "wallpapers").apply { mkdirs() }
            // A fresh file name every time. Reusing one name made the path (and Coil's cache key)
            // identical, so a new wallpaper was not shown until the app restarted.
            val file = File(wallpaperDir, "bg_${System.currentTimeMillis()}.jpg")
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(file).use { output ->
                    input.copyTo(output)
                }
            }
            wallpaperDir.listFiles()?.filter { it != file }?.forEach { it.delete() }
            file.absolutePath
        } catch (e: Exception) {
            e.printStackTrace()
            uri.toString()
        }
    }

    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        uri?.let {
            val localPath = copyUriToLocalWallpaperFile(it) ?: it.toString()
            wallpaperUri = localPath
            hideVectors = true
            onHideVectorsToggled(true)
            // A newly imported wallpaper starts untouched: no blur and no dimming (the person can add either afterwards).
            blurRadius = ThemePreferences.DEFAULT_WALLPAPER_BLUR_DP
            wallpaperAlpha = ThemePreferences.DEFAULT_WALLPAPER_ALPHA
            onWallpaperChanged(localPath, blurRadius)
            onWallpaperAlphaChanged(wallpaperAlpha)

            scope.launch {
                try {
                    context.contentResolver.openInputStream(it)?.use { stream ->
                        val bitmap = BitmapFactory.decodeStream(stream)
                        if (bitmap != null) {
                            val extracted = PaletteEngine.extractNoteThemeFromBitmap(bitmap)
                            pendingExtractedTheme = extracted.copy(
                                customImageUri = localPath,
                                selectedPreset = currentPreset
                            )
                            showExtractionPrompt = true
                        }
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
        }
    }

    // Color Extraction Confirmation Prompt Dialog
    if (showExtractionPrompt && pendingExtractedTheme != null) {
        val theme = pendingExtractedTheme!!
        GlassDialog(
            title = "Use extracted colors?",
            subtitle = "From your wallpaper",
            icon = Icons.Rounded.Palette,
            onDismiss = { showExtractionPrompt = false },
            footer = {
                GlassButton(
                    text = "Wallpaper only",
                    onClick = {
                        onWallpaperChanged(wallpaperUri, blurRadius)
                        showExtractionPrompt = false
                    },
                    modifier = Modifier.weight(1f)
                )
                GlassButton(
                    text = "Apply both",
                    filled = true,
                    onClick = {
                        onThemeExtracted(theme)
                        onWallpaperChanged(wallpaperUri, blurRadius)
                        showExtractionPrompt = false
                        onDismiss()
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        ) {
            Text(
                text = "We found the main colors in your background image. Update the interface colors to match?",
                style = HandwritingTypography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                theme.dominantColorsHex.forEach { hex ->
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(PaletteEngine.hexToColor(hex))
                            .border(1.dp, Color.White.copy(alpha = 0.8f), CircleShape)
                    )
                }
            }
        }
    }

    val accent = glassAccent()
    val accent2 = glassAccent2()
    val swipePrefs = remember { context.getSharedPreferences("app_swipe_settings", Context.MODE_PRIVATE) }
    var oasisSensitivity by remember { mutableFloatStateOf(swipePrefs.getFloat("oasis_sensitivity", 5f)) }

    GlassDialog(
        title = "Settings & Studio",
        icon = Icons.Rounded.Palette,
        onDismiss = onDismiss,
        footer = {
            GlassButton(text = "Done", onClick = onDismiss, modifier = Modifier.weight(1f), filled = true)
        }
    ) {
        // ---- Appearance: everything that changes how the whole app looks ----
        var showRemoteAi by remember { mutableStateOf(false) }
        var aiSource by remember { mutableStateOf(com.mucephei.app.ai.RemoteAi.sourceLabel(context)) }
        GlassSection(title = "AI model", icon = com.mucephei.app.ui.components.AppIcons.Sparkles) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = aiSource,
                    style = HandwritingTypography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                GlassButton(text = "Remote AI", onClick = { showRemoteAi = true })
            }
        }
        if (showRemoteAi) {
            com.mucephei.app.ui.components.RemoteAiDialog(onDismiss = {
                showRemoteAi = false
                aiSource = com.mucephei.app.ai.RemoteAi.sourceLabel(context)
            })
        }

        com.mucephei.app.ui.components.AiPersonalizationSections()

        GlassSection(title = "Appearance", icon = Icons.Rounded.ColorLens) {
            GlassSwitchRow(
                title = "Auto switch theme",
                subtitle = "Switch to Starry Night automatically after dark",
                checked = autoNightMode,
                onCheckedChange = {
                    autoNightMode = it
                    onAutoNightModeToggled(it)
                },
                icon = Icons.Rounded.AutoAwesome
            )
            GlassSwitchRow(
                title = "Glassify all themes",
                subtitle = "Frosted glass panes, glow and the aurora backdrop",
                checked = glassifyEnabled,
                onCheckedChange = {
                    glassifyEnabled = it
                    onGlassifyToggled(it)
                },
                icon = Icons.Rounded.AutoAwesome
            )
            val appIconsContext = androidx.compose.ui.platform.LocalContext.current
            GlassSwitchRow(
                title = "App icons",
                subtitle = "Shows the icon of each app you shared notes from, next to the filter. Tap one to see only its notes.",
                checked = com.mucephei.app.util.ShareSource.showIcons,
                onCheckedChange = { com.mucephei.app.util.ShareSource.setShowIcons(appIconsContext, it) },
                icon = Icons.Rounded.AutoAwesome
            )

            Text(
                "Theme preset",
                style = HandwritingTypography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            // Two collapsible categories; the one holding the current theme starts open.
            val gradientSelected = selectedPreset in ThemePreset.GRADIENT
            var scenicOpen by rememberSaveable { mutableStateOf(!gradientSelected) }
            var gradientOpen by rememberSaveable { mutableStateOf(gradientSelected) }
            val chooseTheme: (ThemePreset) -> Unit = {
                selectedPreset = it
                onPresetSelected(it)
            }
            ThemeCategory(
                title = "Scenic",
                count = PRESET_THEMES.size,
                expanded = scenicOpen,
                onToggle = { scenicOpen = !scenicOpen }
            ) { PresetGrid(PRESET_THEMES, selectedPreset, chooseTheme) }
            ThemeCategory(
                title = "Gradient",
                count = GRADIENT_THEMES.size,
                expanded = gradientOpen,
                onToggle = { gradientOpen = !gradientOpen }
            ) { PresetGrid(GRADIENT_THEMES, selectedPreset, chooseTheme) }

            Text(
                "Text & reader size",
                style = HandwritingTypography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            val fontScales = listOf(0.85f, 1.0f, 1.15f)
            GlassSegmented(
                options = listOf("Small", "Medium", "Large"),
                selectedIndex = fontScales.indexOf(fontScale).let { if (it < 0) 1 else it },
                onSelect = {
                    fontScale = fontScales[it]
                    onFontScaleChanged(fontScales[it])
                }
            )
        }

        // ---- Background: wallpaper, blur, vector art ----
        GlassSection(
            title = "Background",
            icon = Icons.Rounded.Wallpaper,
            description = "A wallpaper replaces the theme scene, and the glow takes its colours."
        ) {
            val wallpaperShape = RoundedCornerShape(18.dp)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(120.dp)
                    .clip(wallpaperShape)
                    .background(Color.White.copy(alpha = 0.07f))
                    .border(1.dp, accent.copy(alpha = 0.40f), wallpaperShape)
                    .clickable { imagePickerLauncher.launch("image/*") },
                contentAlignment = Alignment.Center
            ) {
                if (!wallpaperUri.isNullOrBlank()) {
                    AsyncImage(
                        model = wallpaperUri,
                        contentDescription = "Background wallpaper",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .background(Color.Black.copy(alpha = 0.45f))
                            .padding(6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Tap to change wallpaper", style = HandwritingTypography.labelMedium, color = Color.White)
                    }
                } else {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Rounded.Image, contentDescription = "Import wallpaper", tint = accent, modifier = Modifier.size(30.dp))
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            "Tap to import a wallpaper image",
                            style = HandwritingTypography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
                        )
                    }
                }
            }

            if (!wallpaperUri.isNullOrBlank()) {
                GlassSliderRow(
                    label = "Wallpaper blur",
                    valueText = "${blurRadius.toInt()}dp",
                    value = blurRadius,
                    onValueChange = {
                        blurRadius = it
                        onWallpaperChanged(wallpaperUri, blurRadius)
                    },
                    valueRange = 0f..25f
                )
                GlassSliderRow(
                    // The value is the strength of a layer in the theme's background colour drawn OVER the wallpaper:
                    // 0% shows the picture as it is, 100% hides it. (It used to be called "visibility", which says the opposite.)
                    label = "Wallpaper dimming",
                    valueText = "${(wallpaperAlpha * 100).toInt()}%",
                    value = wallpaperAlpha,
                    onValueChange = {
                        wallpaperAlpha = it
                        onWallpaperAlphaChanged(it)
                    },
                    valueRange = 0f..1.00f
                )
                GlassButton(
                    text = "Remove wallpaper",
                    onClick = {
                        wallpaperUri = null
                        onWallpaperChanged(null, 0f)
                    },
                    modifier = Modifier.fillMaxWidth(),
                    tint = Color(0xFFFF7A70)
                )
            }

            GlassSwitchRow(
                title = "Scenery",
                subtitle = "Sun, stars and the horizon silhouettes",
                checked = !hideVectors,
                onCheckedChange = {
                    hideVectors = !it
                    onHideVectorsToggled(!it)
                },
                icon = Icons.Rounded.WaterDrop
            )

            if (!hideVectors) {
                val themeContext = androidx.compose.ui.platform.LocalContext.current
                GlassSwitchRow(
                    title = "Animate",
                    subtitle = "Gently moves the scenery: clouds, stars, petals, snow, water. Off by default; while it is off nothing is loaded or drawn.",
                    checked = com.mucephei.app.theme.SceneryAnimation.enabled,
                    onCheckedChange = {
                        com.mucephei.app.theme.SceneryAnimation.set(com.mucephei.app.theme.ThemePreferences(themeContext), it)
                    },
                    icon = Icons.Rounded.AutoAwesome
                )
            }
        }

        // The Oasis toolbar sensitivity slider is hidden for now. The value still defaults to 5
        // (see OasisBottomBar) and is still read from the "oasis_sensitivity" preference.
        // // ---- Gestures ----
        // GlassSection(
        // title = "Gestures",
        // icon = Icons.Rounded.TouchApp,
        // description = "Capsule and Haven follow your finger directly: swipe anywhere on the screen."
        // ) {
        // GlassSliderRow(
        // label = "Oasis toolbar sensitivity",
        // valueText = "${oasisSensitivity.toInt()}",
        // value = oasisSensitivity,
        // onValueChange = {
        // oasisSensitivity = it
        // swipePrefs.edit().putFloat("oasis_sensitivity", it).apply()
        // },
        // valueRange = 5f..40f,
        // hint = "Swipe the browser's bottom bar to leave Oasis. Lower = more sensitive."
        // )
        // }

        // ---- Backup ----
        GlassSection(
            title = "Backup & restore",
            icon = Icons.Rounded.Backup,
            description = "Notes, settings, Haven chats, the Oasis browser and more, in one file."
        ) {
            GlassButton(
                text = "Open backup & restore",
                icon = Icons.Rounded.Backup,
                filled = true,
                modifier = Modifier.fillMaxWidth(),
                onClick = { showBackupDialog = true }
            )
        }
        if (showBackupDialog) {
            BackupDialog(engine = backupEngine, onDismiss = { showBackupDialog = false })
        }

        // ---- Link an app ----
        GlassSection(
            title = "Link an app",
            icon = Icons.Rounded.Backup,
            description = "Connect MuCephei with Cosmoscope, the sky atlas."
        ) {
            GlassButton(
                text = "Open link settings",
                modifier = Modifier.fillMaxWidth(),
                onClick = { showLinkDialog = true }
            )
        }
        if (showLinkDialog) {
            com.mucephei.app.ui.dialogs.LinkAnAppDialog(onDismiss = { showLinkDialog = false })
        }

        // ---- App updates ----
        val updateContext = androidx.compose.ui.platform.LocalContext.current
        val updateScope = androidx.compose.runtime.rememberCoroutineScope()
        var checkingUpdate by remember { mutableStateOf(false) }
        var updateMessage by remember { mutableStateOf("") }
        var foundUpdate by remember { mutableStateOf<com.mucephei.app.update.UpdateInfo?>(null) }
        val installedVersion = remember {
            updateContext.packageManager.getPackageInfo(updateContext.packageName, 0).versionName.orEmpty()
        }
        GlassSection(
            title = "App updates",
            icon = Icons.Rounded.SystemUpdate,
            description = "You have version $installedVersion."
        ) {
            GlassButton(
                text = if (checkingUpdate) "Checking\u2026" else "Check for updates",
                icon = Icons.Rounded.SystemUpdate,
                filled = true,
                enabled = !checkingUpdate,
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    checkingUpdate = true
                    updateMessage = ""
                    updateScope.launch {
                        val manager = com.mucephei.app.update.UpdateManager
                        val before = manager.lastChecked(updateContext)
                        val info = manager.checkForUpdates(updateContext, force = true)
                        if (info != null) {
                            foundUpdate = info
                        } else {
                            // Without a fresh answer, "up to date" would be a guess.
                            updateMessage = if (manager.lastChecked(updateContext) != before) "MuCephei is up to date."
                            else "Could not check. Check your connection and try again."
                        }
                        checkingUpdate = false
                    }
                }
            )
            if (updateMessage.isNotEmpty()) {
                Text(updateMessage, style = HandwritingTypography.labelMedium, color = MaterialTheme.colorScheme.onSurface)
            }
        }
        foundUpdate?.let { info ->
            com.mucephei.app.ui.dialogs.UpdateAvailableDialog(
                updateInfo = info,
                forced = com.mucephei.app.update.UpdateManager.isForced(updateContext, info),
                onDismiss = { foundUpdate = null }
            )
        }
    }
}

private fun Color.luminance(): Float {
    val r = red
    val g = green
    val b = blue
    return 0.2126f * r + 0.7152f * g + 0.0722f * b
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun CustomThemeDialogPreview() {
    CustomThemeDialog(
        onPresetSelected = {},
        onThemeExtracted = {},
        onDismiss = {}
    )
}


@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun ThemeCategoryPreview() {
    ThemeCategory(
        title = "Preview",
        count = 1,
        expanded = true,
        onToggle = {},
        content = {}
    )
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun PresetGridPreview() {
    PresetGrid(
        items = PRESET_THEMES,
        selected = com.mucephei.app.data.model.ThemePreset.USHIRO,
        onSelect = {}
    )
}

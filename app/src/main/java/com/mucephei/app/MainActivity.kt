package com.mucephei.app

import com.mucephei.app.ui.components.LocalAskAi
import com.mucephei.app.ui.components.AskAiHost
import com.mucephei.app.ui.components.AskAiController
import androidx.compose.ui.graphics.luminance
import androidx.compose.runtime.produceState
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import coil.compose.AsyncImage
import com.google.gson.Gson
import com.mucephei.app.data.model.MediaItem
import com.mucephei.app.data.model.MediaItemType
import com.mucephei.app.data.model.MediaMetadata
import com.mucephei.app.util.LocalHighestRefreshRate
import com.mucephei.app.util.preferredHighestRefreshRate
import com.mucephei.app.util.rememberHighestRefreshRate
import com.mucephei.app.data.model.Note
import com.mucephei.app.data.model.NoteTheme
import com.mucephei.app.data.model.ThemePreset
import com.mucephei.app.sync.ConnectionManager
import com.mucephei.app.sync.ConnectionProfile
import com.mucephei.app.sync.OpenVpnEngine
import com.mucephei.app.theme.GlassMaterialTheme
import com.mucephei.app.theme.HandwritingTypography
import com.mucephei.app.theme.PaletteEngine
import com.mucephei.app.theme.ThemePreferences
import com.mucephei.app.ui.screens.BackupDialog
import com.mucephei.app.ui.screens.CrashRecoveryDialog
import com.mucephei.app.ui.screens.RestoreReportDialog
import com.mucephei.app.sync.backup.CrashGuard
import com.mucephei.app.ui.screens.Capsule
import com.mucephei.app.ui.screens.HavenRequest
import com.mucephei.app.ui.screens.MainPagerContainer
import com.mucephei.app.ui.screens.NoteDetailScreen
import com.mucephei.app.ui.screens.oasis.OasisOpenRequest
import com.mucephei.app.ui.dialogs.HavenShare
import com.mucephei.app.ui.dialogs.HavenShareSheet
import com.mucephei.app.ui.components.extractUrls
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.Calendar

class MainActivity : ComponentActivity() {

    var sharedNoteId by mutableStateOf<String?>(null)
        private set

    var oasisRequest by mutableStateOf<OasisOpenRequest?>(null)
        private set

    var havenShare by mutableStateOf<HavenShare?>(null)
        private set

    /** Opens [url] in Oasis (a blank url just brings Oasis to the front). */
    fun openUrlInOasis(url: String) {
        oasisRequest = OasisOpenRequest(url)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Request absolute highest refresh rate available asynchronously after view attachment for buttery smooth animations across all frame rates (90Hz, 120Hz, 144Hz, etc.)
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
            window.decorView.post {
                window.decorView.display?.let { display ->
                    val highestMode = display.supportedModes.maxByOrNull { it.refreshRate }
                    if (highestMode != null && highestMode.refreshRate > 60f) {
                        window.attributes = window.attributes.apply {
                            preferredDisplayModeId = highestMode.modeId
                            preferredRefreshRate = highestMode.refreshRate
                        }
                    }
                }
            }
        }

        // Full screen: the app draws under the notch / camera cut-out as well as under the system bars.
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode =
                    android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        // Only act on a fresh launch; after a rotation the same intent must not run again.
        if (savedInstanceState == null) handleIncomingIntent(intent)

        val themePrefs = ThemePreferences(this)
        com.mucephei.app.theme.SceneryAnimation.load(themePrefs)
        com.mucephei.app.util.ShareSource.loadSettings(this)
        com.mucephei.app.ui.components.MarkdownSymbols.load(this)
        val app = application as MuCepheiApplication

        setContent {
            val highestRefreshRate = rememberHighestRefreshRate()
            val isSystemDark = isSystemInDarkTheme()
            val currentHour = remember { Calendar.getInstance().get(Calendar.HOUR_OF_DAY) }
            val isNightTime = remember(currentHour) { currentHour >= 19 || currentHour < 7 }

            var selectedPreset by remember { mutableStateOf(themePrefs.selectedPreset) }
            var customTheme by remember { mutableStateOf(themePrefs.customTheme) }
            val wallpaperPath by themePrefs.wallpaperFlow.collectAsState()
            var blurRadius by remember { mutableFloatStateOf(themePrefs.blurRadius) }
            var wallpaperAlpha by remember { mutableFloatStateOf(themePrefs.wallpaperAlpha) }
            var vectorOpacity by remember { mutableFloatStateOf(themePrefs.vectorOpacity) }
            var hideVectors by remember { mutableStateOf(themePrefs.hideVectors) }
            var isAutoNightMode by remember { mutableStateOf(themePrefs.autoNightModeEnabled) }
            var fontScale by remember { mutableFloatStateOf(themePrefs.fontScale) }
            var isGridView by remember { mutableStateOf(themePrefs.isGridView) }
            var glassifyEnabled by remember { mutableStateOf(themePrefs.glassifyEnabled) }

            // Dynamic Auto-Night Mode switch
            val activePreset = remember(selectedPreset, isAutoNightMode, isSystemDark, isNightTime) {
                // Auto night: any daytime theme becomes Starry Night after dark.
                if (isAutoNightMode && (isSystemDark || isNightTime) &&
                    selectedPreset != ThemePreset.STARRY_NIGHT && selectedPreset != ThemePreset.NIGHT && selectedPreset != ThemePreset.AURORA && selectedPreset != ThemePreset.FIREFLIES && selectedPreset != ThemePreset.USHIRO && selectedPreset != ThemePreset.CUSTOM_IMAGE &&
                    selectedPreset !in ThemePreset.DARK_GRADIENT
                ) {
                    ThemePreset.STARRY_NIGHT
                } else {
                    selectedPreset
                }
            }

            val colorScheme = remember(customTheme, activePreset, isSystemDark, wallpaperPath, glassifyEnabled) {
                PaletteEngine.buildColorScheme(
                    theme = customTheme,
                    preset = activePreset,
                    isSystemDark = isSystemDark,
                    hasWallpaper = !wallpaperPath.isNullOrBlank(),
                    glassifyEnabled = glassifyEnabled
                )
            }

            // Glow colours follow the wallpaper's own palette whenever one is set.
            val wallpaperGlow by produceState<Pair<androidx.compose.ui.graphics.Color, androidx.compose.ui.graphics.Color>?>(
                initialValue = null,
                key1 = wallpaperPath
            ) {
                val path = wallpaperPath
                value = if (path.isNullOrBlank()) null else withContext(Dispatchers.IO) {
                    PaletteEngine.extractGlowColors(path)
                }
            }

            // Brightness of the wallpaper's top and bottom edges, to pick light/dark system icons.
            val wallpaperEdges by produceState<Pair<Float, Float>?>(initialValue = null, key1 = wallpaperPath) {
                val path = wallpaperPath
                value = if (path.isNullOrBlank()) null else withContext(Dispatchers.IO) {
                    PaletteEngine.edgeLuminances(path)
                }
            }

            // System bars are fully transparent, so the status bar and the navigation bar are simply the
            // theme's sky (or the wallpaper) showing through. Only the icon colour adapts.
            SideEffect {
                val bgLum = colorScheme.background.luminance()
                val a = wallpaperAlpha
                val edges = wallpaperEdges
                val topLum = if (wallpaperPath != null && edges != null) edges.first * (1f - a) + bgLum * a else bgLum
                val bottomLum = if (wallpaperPath != null && edges != null) edges.second * (1f - a) + bgLum * a else bgLum
                val clear = android.graphics.Color.TRANSPARENT

                enableEdgeToEdge(
                    statusBarStyle = if (topLum < 0.5f) {
                        SystemBarStyle.dark(clear)
                    } else {
                        SystemBarStyle.light(clear, clear)
                    },
                    navigationBarStyle = if (bottomLum < 0.5f) {
                        SystemBarStyle.dark(clear)
                    } else {
                        SystemBarStyle.light(clear, clear)
                    }
                )
                hideStatusBar()
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                    window.isNavigationBarContrastEnforced = false
                    window.isStatusBarContrastEnforced = false
                }
            }

            val askAiController = remember { AskAiController() }
            // Remembered so providing it does not restart the whole UI on every recomposition.
            val linkOpener = remember {
                { url: String ->
                    askAiController.close()
                    openUrlInOasis(url)
                }
            }

            // Apply font density scale multiplier
            val fontDensity = LocalDensity.current
            val customDensity = remember(fontDensity, fontScale) {
                Density(
                    density = fontDensity.density,
                    fontScale = fontDensity.fontScale * fontScale
                )
            }

            // Detect LTR vs RTL language orientation automatically
            val isRtl = android.text.TextUtils.getLayoutDirectionFromLocale(java.util.Locale.getDefault()) == android.view.View.LAYOUT_DIRECTION_RTL
            val appLayoutDirection = if (isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr

            CompositionLocalProvider(
                LocalDensity provides customDensity,
                LocalLayoutDirection provides appLayoutDirection,
                LocalHighestRefreshRate provides highestRefreshRate,
                LocalAskAi provides askAiController,
                com.mucephei.app.ui.components.LocalLinkOpener provides linkOpener
            ) {
                GlassMaterialTheme(
                    colorScheme = colorScheme,
                    typography = HandwritingTypography,
                    glassify = glassifyEnabled,
                    glowOverride = wallpaperGlow
                ) {
                    Box(modifier = Modifier.fillMaxSize().preferredHighestRefreshRate()) {
                        // 1. Base theme background color fill (skipped if custom wallpaper is active to eliminate GPU overdraw)
                        if (wallpaperPath == null) {
                            com.mucephei.app.theme.GlassBackdrop(
                                preset = activePreset,
                                colorScheme = MaterialTheme.colorScheme
                            )
                        }

                        // 2. Custom background wallpaper layer (visible everywhere behind content)
                        wallpaperPath?.let { uri ->
                            AsyncImage(
                                model = uri,
                                contentDescription = "Custom background",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .then(
                                        if (blurRadius > 0f) {
                                            Modifier.blur(blurRadius.dp)
                                        } else {
                                            Modifier
                                        }
                                    )
                            )
                        }

                        // 3. Theme Vector Background artwork on top of wallpaper/background (Auto-hidden when custom wallpaper is set or hidden by user)
                        val showVectors = wallpaperPath == null && !hideVectors
                        com.mucephei.app.theme.ThemeVectorBackground(
                            preset = activePreset,
                            accentColor = MaterialTheme.colorScheme.primary,
                            visible = showVectors,
                            animate = com.mucephei.app.theme.SceneryAnimation.enabled
                        )

                        // 4. Main App Navigation Surface
                        Surface(
                            modifier = Modifier.fillMaxSize(),
                            color = if (wallpaperPath != null) {
                                MaterialTheme.colorScheme.background.copy(alpha = wallpaperAlpha)
                            } else {
                                Color.Transparent
                            }
                        ) {
                            MuCephiAppNavigation(
                                app = app,
                                initialSharedNoteId = sharedNoteId,
                                oasisRequest = oasisRequest,
                                onOasisRequestConsumed = { oasisRequest = null },
                                havenShare = havenShare,
                                onHavenShareConsumed = { havenShare = null },
                                onSharedNoteConsumed = { sharedNoteId = null },
                                currentPreset = selectedPreset,
                                currentWallpaperUri = wallpaperPath,
                                currentBlurRadius = blurRadius,
                                currentWallpaperAlpha = wallpaperAlpha,
                                currentVectorOpacity = vectorOpacity,
                                isHideVectors = hideVectors,
                                isAutoNightMode = isAutoNightMode,
                                fontScale = fontScale,
                                isGridView = isGridView,
                                isGlassifyEnabled = glassifyEnabled,
                                onCustomThemeExtracted = { extracted ->
                                    // Older stored themes can carry a preset name that no longer exists.
                                    val extractedPreset = (extracted.selectedPreset as ThemePreset?) ?: ThemePreset.CUSTOM_IMAGE
                                    customTheme = extracted
                                    selectedPreset = extractedPreset
                                    // wallpaperPath updated via flow
                                    themePrefs.customTheme = extracted
                                    themePrefs.selectedPreset = extractedPreset
                                    themePrefs.wallpaperPath = extracted.customImageUri
                                    if (extracted.customImageUri != null) {
                                        hideVectors = true
                                        themePrefs.hideVectors = true
                                    }
                                },
                                onPresetSelected = { preset ->
                                    selectedPreset = preset
                                    customTheme = null
                                    themePrefs.selectedPreset = preset
                                    themePrefs.customTheme = null
                                },
                                onWallpaperChanged = { path, radius ->
                                    val isNewWallpaper = wallpaperPath == null && path != null
                                    val newRadius = if (isNewWallpaper) ThemePreferences.DEFAULT_WALLPAPER_BLUR_DP else radius
                                    val newAlpha = if (isNewWallpaper) ThemePreferences.DEFAULT_WALLPAPER_ALPHA else wallpaperAlpha
                                    blurRadius = newRadius
                                    wallpaperAlpha = newAlpha
                                    themePrefs.wallpaperPath = path
                                    themePrefs.blurRadius = newRadius
                                    themePrefs.wallpaperAlpha = newAlpha
                                    if (path != null) {
                                        hideVectors = true
                                        themePrefs.hideVectors = true
                                    }
                                },
                                onWallpaperAlphaChanged = { alpha ->
                                    wallpaperAlpha = alpha
                                    themePrefs.wallpaperAlpha = alpha
                                },
                                onVectorOpacityChanged = { opacity ->
                                    vectorOpacity = opacity
                                    themePrefs.vectorOpacity = opacity
                                },
                                onHideVectorsToggled = { hide ->
                                    hideVectors = hide
                                    themePrefs.hideVectors = hide
                                },
                                onAutoNightModeToggled = { enabled ->
                                    isAutoNightMode = enabled
                                    themePrefs.autoNightModeEnabled = enabled
                                },
                                onFontScaleChanged = { scale ->
                                    fontScale = scale
                                    themePrefs.fontScale = scale
                                },
                                onGridViewToggled = { grid ->
                                    isGridView = grid
                                    themePrefs.isGridView = grid
                                },
                                onGlassifyToggled = { enabled ->
                                    glassifyEnabled = enabled
                                    themePrefs.glassifyEnabled = enabled
                                }
                            )
                        }

                        // 5. Ask AI: a glass sheet that floats over whichever screen is open
                        AskAiHost(askAiController)

                        // 6. A linked app (Cosmoscope) offers a wallpaper: confirm first, then use the same steps as Settings > wallpaper.
                        com.mucephei.app.link.LinkWallpaperHost(onApply = { path ->
                            val isNewWallpaper = wallpaperPath == null
                            val newRadius = if (isNewWallpaper) ThemePreferences.DEFAULT_WALLPAPER_BLUR_DP else blurRadius
                            val newAlpha = if (isNewWallpaper) ThemePreferences.DEFAULT_WALLPAPER_ALPHA else wallpaperAlpha
                            blurRadius = newRadius
                            wallpaperAlpha = newAlpha
                            themePrefs.wallpaperPath = path
                            themePrefs.blurRadius = newRadius
                            themePrefs.wallpaperAlpha = newAlpha
                            hideVectors = true
                            themePrefs.hideVectors = true
                        })

                        // 7. The tiny "i": the credit of a wallpaper that came from a linked app. Nothing is drawn for any other wallpaper.
                        com.mucephei.app.link.WallpaperCreditBadge(
                            wallpaperPath = wallpaperPath,
                            modifier = Modifier.align(androidx.compose.ui.Alignment.BottomStart)
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    /** The status bar stays hidden everywhere in the app; swiping down from the top edge peeks at it. */
    private fun hideStatusBar() {
        val controller = androidx.core.view.WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior =
            androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(androidx.core.view.WindowInsetsCompat.Type.statusBars())
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // The system can bring the bar back (dialogs, keyboard, returning from another app).
        if (hasFocus) hideStatusBar()
    }

    override fun onResume() {
        super.onResume()
        hideStatusBar()
        try {
            reportFullyDrawn()
        } catch (_: Throwable) {
            // Ignore
        }
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        val app = application as MuCepheiApplication
        // Which launcher entry was used (see the activity-aliases in the manifest).
        val entry = intent.component?.className.orEmpty()
        val toHaven = entry.endsWith("ShareToHaven")
        val toOasis = entry.endsWith("ShareToOasis")
        when (intent.action) {
            com.mucephei.app.link.LinkConstants.ACTION_SET_WALLPAPER -> {
                // A linked app offers a picture. Copy it to the cache and ask the person; nothing changes until they confirm.
                val offer = intent
                lifecycleScope.launch { com.mucephei.app.link.LinkWallpaper.receive(applicationContext, offer) }
            }
            Intent.ACTION_MAIN -> {
                if (entry.endsWith("OasisLauncher")) openUrlInOasis("")
            }
            Intent.ACTION_VIEW -> {
                val uri = intent.data
                if (uri != null && (uri.scheme == "http" || uri.scheme == "https")) {
                    openUrlInOasis(uri.toString())
                } else if (uri != null && entry.endsWith("OasisLauncher")) {
                    openUrlInOasis("")
                }
            }
            Intent.ACTION_SEND -> {
                val type = intent.type ?: ""
                if (type.startsWith("text/") && (toHaven || toOasis)) {
                    val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
                    if (!sharedText.isNullOrBlank()) {
                        if (toHaven) {
                            havenShare = HavenShare(sharedText)
                        } else {
                            val link = extractUrls(sharedText).firstOrNull()
                            openUrlInOasis(
                                link ?: "https://www.google.com/search?q=${Uri.encode(sharedText.trim().take(300))}"
                            )
                        }
                    }
                } else if (type.startsWith("text/")) {
                    val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
                    val subject = intent.getStringExtra(Intent.EXTRA_SUBJECT)
                    val title = subject ?: ""
                    if (!sharedText.isNullOrBlank()) {
                        val source = com.mucephei.app.util.ShareSource.detect(this, intent, sharedText)
                        lifecycleScope.launch(Dispatchers.IO) {
                            source?.let { com.mucephei.app.util.ShareSource.capture(applicationContext, it) }
                            val note = Note(title = title, bodyText = sharedText, sourceApp = source)
                            app.repository.saveNote(note)
                            withContext(Dispatchers.Main) {
                                sharedNoteId = note.id
                                Toast.makeText(this@MainActivity, "Shared text saved as note", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                } else {
                    val uri = intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
                    if (uri != null) {
                        val source = com.mucephei.app.util.ShareSource.detect(this, intent, null)
                        lifecycleScope.launch(Dispatchers.IO) {
                            try {
                                source?.let { com.mucephei.app.util.ShareSource.capture(applicationContext, it) }
                                val mediaItem = copyUriToMediaDirectory(uri, type)
                                if (mediaItem != null) {
                                    val note = Note(
                                        title = "",
                                        bodyText = intent.getStringExtra(Intent.EXTRA_TEXT) ?: "",
                                        media = listOf(mediaItem),
                                        sourceApp = source
                                    )
                                    app.repository.saveNote(note)
                                    withContext(Dispatchers.Main) {
                                        sharedNoteId = note.id
                                        Toast.makeText(this@MainActivity, "Shared file attached to note", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            } catch (e: Exception) {
                                e.printStackTrace()
                            }
                        }
                    }
                }
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val uris = intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)
                if (!uris.isNullOrEmpty()) {
                    val type = intent.type ?: "*/*"
                    val source = com.mucephei.app.util.ShareSource.detect(this, intent, null)
                    lifecycleScope.launch(Dispatchers.IO) {
                        try {
                            source?.let { com.mucephei.app.util.ShareSource.capture(applicationContext, it) }
                            val mediaItems = mutableListOf<MediaItem>()
                            uris.forEach { uri ->
                                copyUriToMediaDirectory(uri, type)?.let { mediaItems.add(it) }
                            }
                            if (mediaItems.isNotEmpty()) {
                                val note = Note(
                                    title = "",
                                    bodyText = intent.getStringExtra(Intent.EXTRA_TEXT) ?: "",
                                    media = mediaItems,
                                    sourceApp = source
                                )
                                app.repository.saveNote(note)
                                withContext(Dispatchers.Main) {
                                    sharedNoteId = note.id
                                    Toast.makeText(this@MainActivity, "Shared files attached to note", Toast.LENGTH_SHORT).show()
                                }
                            }
                        } catch (e: Exception) {
                            e.printStackTrace()
                        }
                    }
                }
            }
        }
    }

    private fun copyUriToMediaDirectory(uri: Uri, mimeType: String): MediaItem? {
        val app = application as MuCepheiApplication
        val mediaDir = app.repository.mediaDirectory
        var originalName = "shared_${System.currentTimeMillis()}"
        try {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        originalName = cursor.getString(idx) ?: originalName
                    }
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        if (originalName.startsWith("shared_") && uri.lastPathSegment != null) {
            originalName = uri.lastPathSegment ?: originalName
        }

        val destFile = com.mucephei.app.util.MediaNames.uniqueTarget(mediaDir, originalName, "shared_${System.currentTimeMillis()}")
        contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(destFile).use { output ->
                input.copyTo(output)
            }
        }

        if (!destFile.exists() || destFile.length() == 0L) return null

        val itemType = when {
            mimeType.startsWith("image/") -> MediaItemType.PHOTO
            mimeType.startsWith("video/") -> MediaItemType.VIDEO
            mimeType.startsWith("audio/") -> MediaItemType.AUDIO
            else -> MediaItemType.DOCUMENT
        }

        return MediaItem(
            type = itemType,
            uri = destFile.absolutePath,
            metadata = MediaMetadata(
                title = originalName,
                fileName = originalName,
                mimeType = mimeType,
                fileSize = destFile.length()
            )
        )
    }
}

@Composable
fun MuCephiAppNavigation(
    app: MuCepheiApplication,
    initialSharedNoteId: String?,
    oasisRequest: OasisOpenRequest?,
    onOasisRequestConsumed: () -> Unit,
    havenShare: HavenShare?,
    onHavenShareConsumed: () -> Unit,
    onSharedNoteConsumed: () -> Unit,
    currentPreset: ThemePreset,
    currentWallpaperUri: String?,
    currentBlurRadius: Float,
    currentWallpaperAlpha: Float,
    currentVectorOpacity: Float,
    isHideVectors: Boolean,
    isAutoNightMode: Boolean,
    fontScale: Float,
    isGridView: Boolean,
    isGlassifyEnabled: Boolean,
    onCustomThemeExtracted: (NoteTheme) -> Unit,
    onPresetSelected: (ThemePreset) -> Unit,
    onWallpaperChanged: (String?, Float) -> Unit,
    onWallpaperAlphaChanged: (Float) -> Unit,
    onVectorOpacityChanged: (Float) -> Unit,
    onHideVectorsToggled: (Boolean) -> Unit,
    onAutoNightModeToggled: (Boolean) -> Unit,
    onFontScaleChanged: (Float) -> Unit,
    onGridViewToggled: (Boolean) -> Unit,
    onGlassifyToggled: (Boolean) -> Unit
) {
    val navController = rememberNavController()
    var showBackupDialog by remember { mutableStateOf(false) }
    var globalHavenRequest by remember { mutableStateOf<HavenRequest?>(null) }

    // A link was sent to Oasis while a note was open: go back to the main pager, which opens it.
    LaunchedEffect(oasisRequest?.nonce) {
        if (oasisRequest != null) navController.popBackStack("main_feed", false)
    }

    if (havenShare != null) {
        HavenShareSheet(
            share = havenShare,
            onChoose = { request ->
                globalHavenRequest = request
                navController.popBackStack("main_feed", false)
                onHavenShareConsumed()
            },
            onDismiss = onHavenShareConsumed
        )
    }

    if (showBackupDialog) {
        BackupDialog(
            engine = app.backupEngine,
            onDismiss = { showBackupDialog = false }
        )
    }

    // If the last session did not end cleanly, say so and offer the gentlest fixes. The app counts as healthy
    // once it has run normally for a few seconds.
    val crashContext = androidx.compose.ui.platform.LocalContext.current
    val crashReport = remember {
        CrashGuard.pendingReport(crashContext, app.startupFixes, app.backupEngine.snapshots().isNotEmpty())
    }
    var showCrashDialog by remember { mutableStateOf(crashReport != null) }
    if (showCrashDialog && crashReport != null) {
        CrashRecoveryDialog(report = crashReport, engine = app.backupEngine, onDismiss = { showCrashDialog = false })
    }
    // The report of a restore that restarted the app, shown once.
    var showRestoreReport by remember {
        mutableStateOf(crashContext.getSharedPreferences("backup_state", android.content.Context.MODE_PRIVATE).contains("last_report"))
    }
    if (showRestoreReport && !showCrashDialog) RestoreReportDialog(onDismiss = { showRestoreReport = false })
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(8000)
        CrashGuard.markHealthy(crashContext)
    }

    NavHost(
        navController = navController,
        startDestination = "main_feed"
    ) {
        composable("main_feed") {
            MainPagerContainer(
                repository = app.repository,
                p2pEngine = app.p2pSyncEngine,
                incomingOasisRequest = oasisRequest,
                onIncomingOasisConsumed = onOasisRequestConsumed,
                incomingNoteId = initialSharedNoteId,
                onIncomingNoteConsumed = onSharedNoteConsumed,
                currentPreset = currentPreset,
                currentWallpaperUri = currentWallpaperUri,
                currentBlurRadius = currentBlurRadius,
                currentWallpaperAlpha = currentWallpaperAlpha,
                currentVectorOpacity = currentVectorOpacity,
                isHideVectors = isHideVectors,
                isAutoNightMode = isAutoNightMode,
                fontScale = fontScale,
                isGridView = isGridView,
                isGlassifyEnabled = isGlassifyEnabled,
                onNoteSelected = {},
                onCreateNewNote = {},
                onOpenBackupDialog = {
                    showBackupDialog = true
                },
                onCustomThemeExtracted = onCustomThemeExtracted,
                onPresetSelected = onPresetSelected,
                onWallpaperChanged = onWallpaperChanged,
                onWallpaperAlphaChanged = onWallpaperAlphaChanged,
                onVectorOpacityChanged = onVectorOpacityChanged,
                onHideVectorsToggled = onHideVectorsToggled,
                onAutoNightModeToggled = onAutoNightModeToggled,
                onFontScaleChanged = onFontScaleChanged,
                onGridViewToggled = onGridViewToggled,
                onGlassifyToggled = onGlassifyToggled,
                externalHavenRequest = globalHavenRequest,
                onExternalRequestConsumed = { globalHavenRequest = null }
            )
        }
    }
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun MuCephiAppNavigationPreview() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val app = remember { (context.applicationContext as? MuCepheiApplication) ?: MuCepheiApplication() }
    MuCephiAppNavigation(
        app = app,
        initialSharedNoteId = null,
        oasisRequest = null,
        onOasisRequestConsumed = {},
        havenShare = null,
        onHavenShareConsumed = {},
        onSharedNoteConsumed = {},
        currentPreset = ThemePreset.DEFAULT,
        currentWallpaperUri = null,
        currentBlurRadius = 10f,
        currentWallpaperAlpha = 0.72f,
        currentVectorOpacity = 0.05f,
        isHideVectors = false,
        isAutoNightMode = false,
        fontScale = 1.0f,
        isGridView = false,
        isGlassifyEnabled = true,
        onCustomThemeExtracted = {},
        onPresetSelected = {},
        onWallpaperChanged = { _, _ -> },
        onWallpaperAlphaChanged = {},
        onVectorOpacityChanged = {},
        onHideVectorsToggled = {},
        onAutoNightModeToggled = {},
        onFontScaleChanged = {},
        onGridViewToggled = {},
        onGlassifyToggled = {}
    )
}


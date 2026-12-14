package com.mucephei.app.theme

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.palette.graphics.Palette
import com.mucephei.app.data.model.NoteTheme
import com.mucephei.app.data.model.ThemePreset

/**
 * PaletteEngine:
 * Generates serene, calm, nostalgic diary color schemes.
 * Supports preset themes, custom image-extracted palettes, and Light/Dark Glass themes.
 * Respects global `glassifyEnabled` setting: when true, applies frosted glass transparency across all themes.
 */
object PaletteEngine {

    /**
     * Extracts muted, serene swatches from Bitmaps for photo-attached notes.
     */
    fun extractNoteThemeFromBitmap(bitmap: Bitmap, isDarkMode: Boolean = false): NoteTheme {
        val palette = Palette.from(bitmap).generate()

        val dominantSwatch = palette.mutedSwatch ?: palette.dominantSwatch ?: palette.lightMutedSwatch
        val secondarySwatch = palette.lightMutedSwatch ?: palette.vibrantSwatch
        val highlightSwatch = palette.darkMutedSwatch ?: dominantSwatch

        val primaryHex = dominantSwatch?.rgb?.toHex() ?: "#7C9885"
        val secondaryHex = secondarySwatch?.rgb?.toHex() ?: "#C98A7C"
        val highlightHex = highlightSwatch?.rgb?.toHex() ?: "#D8B26E"

        val dominantColorInt = dominantSwatch?.rgb ?: AndroidColor.parseColor("#7C9885")

        val darkBgInt = blendColors(dominantColorInt, AndroidColor.parseColor("#1A1C1E"), 0.85f)
        val lightBgInt = blendColors(dominantColorInt, AndroidColor.parseColor("#FBF8F3"), 0.92f)

        val bgInt = if (isDarkMode) darkBgInt else lightBgInt
        val surfaceInt = if (isDarkMode) blendColors(dominantColorInt, AndroidColor.parseColor("#24272B"), 0.80f) else blendColors(dominantColorInt, AndroidColor.parseColor("#FFFDF9"), 0.88f)

        val textInt = calculateWcagTextOnBackground(bgInt)

        return NoteTheme(
            dominantColorsHex = listOf(primaryHex, secondaryHex, highlightHex),
            backgroundColorHex = bgInt.toHex(),
            surfaceColorHex = surfaceInt.toHex(),
            textColorHex = textInt.toHex(),
            accentColorHex = secondaryHex,
            selectedPreset = ThemePreset.CUSTOM_IMAGE
        )
    }

    /**
     * Builds a Compose ColorScheme based on the selected ThemePreset and/or custom NoteTheme.
     */
    fun buildColorScheme(
        theme: NoteTheme? = null,
        preset: ThemePreset? = null,
        isSystemDark: Boolean,
        hasWallpaper: Boolean = false,
        glassifyEnabled: Boolean = true
    ): ColorScheme {
        // If a preset is explicitly given, use it
        val effectivePreset = preset
            ?: theme?.selectedPreset
            ?: ThemePreset.DEFAULT

        val baseScheme = when (effectivePreset) {
            ThemePreset.DESERT_DAWN -> desertDawnColorScheme()
            ThemePreset.TWILIGHT_GRADIENT -> twilightGradientColorScheme()
            ThemePreset.STARRY_NIGHT -> starryNightColorScheme()
            ThemePreset.SUNRISE, ThemePreset.SUNSET, ThemePreset.DUSK, ThemePreset.BLUE_HOUR,
            ThemePreset.DAYLIGHT, ThemePreset.NIGHT, ThemePreset.OASIS, ThemePreset.SPRING, ThemePreset.SANDS,
            ThemePreset.TOWERING_SANDS, ThemePreset.WINTER, ThemePreset.AURORA, ThemePreset.FIREFLIES, ThemePreset.FARMHOUSE,
            ThemePreset.USHIRO,
            ThemePreset.LIQUID_JADE, ThemePreset.MIDNIGHT_INK, ThemePreset.LAVENDER_HAZE, ThemePreset.TIDEPOOL,
            ThemePreset.ROSE_SMOKE, ThemePreset.HONEY_DUSK, ThemePreset.SLATE_MIST, ThemePreset.OPAL_DRIFT,
            ThemePreset.PEARL_MILK ->
                DayThemes.of(effectivePreset)?.scheme ?: desertDawnColorScheme()
            ThemePreset.CUSTOM_IMAGE -> {
                if (theme != null) buildCustomColorScheme(theme, isSystemDark, glassifyEnabled)
                else desertDawnColorScheme()
            }
        }

        if (hasWallpaper && theme != null) {
            val extractedPrimary = hexToColor(theme.dominantColorsHex.firstOrNull() ?: "#7C9885")
            val extractedSecondary = hexToColor(theme.accentColorHex)
            val extractedSurface = hexToColor(theme.surfaceColorHex)

            return baseScheme.copy(
                primary = extractedPrimary,
                secondary = extractedSecondary,
                surface = if (glassifyEnabled) extractedSurface.copy(alpha = 0.85f) else extractedSurface,
                surfaceVariant = if (glassifyEnabled) extractedSurface.copy(alpha = 0.75f) else extractedSurface
            )
        }

        return baseScheme
    }

    /**
     * Builds a custom color scheme from an extracted NoteTheme.
     */
    private fun buildCustomColorScheme(theme: NoteTheme, isSystemDark: Boolean, glassify: Boolean = true): ColorScheme {
        val primary = hexToColor(theme.dominantColorsHex.firstOrNull() ?: "#7C9885")
        val secondary = hexToColor(theme.accentColorHex)
        val tertiary = hexToColor(theme.dominantColorsHex.getOrNull(2) ?: "#D8B26E")
        val bg = hexToColor(theme.backgroundColorHex)
        val surface = hexToColor(theme.surfaceColorHex)
        val onText = hexToColor(theme.textColorHex)

        val effectiveSurface = if (glassify) surface.copy(alpha = 0.88f) else surface

        return if (isSystemDark) {
            darkColorScheme(
                primary = primary,
                secondary = secondary,
                tertiary = tertiary,
                background = bg,
                surface = effectiveSurface,
                surfaceVariant = if (glassify) Color(0xCC2F343A) else Color(0xFF2F343A),
                onPrimary = Color.White,
                onSecondary = Color.White,
                onBackground = onText,
                onSurface = onText
            )
        } else {
            lightColorScheme(
                primary = primary,
                secondary = secondary,
                tertiary = tertiary,
                background = bg,
                surface = effectiveSurface,
                surfaceVariant = if (glassify) Color(0xCCF4EFE6) else Color(0xFFF4EFE6),
                onPrimary = Color.White,
                onSecondary = Color.White,
                onBackground = onText,
                onSurface = onText
            )
        }
    }

    // ── Theme colour schemes ──────────────────────────────────
    // All four themes are light-on-glass: white-ish text over a scene. The sky itself is painted by
    // GlassBackdrop / ThemeVectorBackground; these tokens set the accents, the glass tint and the
    // colours used for system bars. primary / secondary are also the default glow colours.

    /** Peach and lavender sky over warm dunes. */
    fun desertDawnColorScheme(): ColorScheme = darkColorScheme(
        primary = Color(0xFFFFA36B),
        onPrimary = Color(0xFF2A1308),
        secondary = Color(0xFFB59BFF),
        onSecondary = Color(0xFF1A1033),
        tertiary = Color(0xFFFF86A8),
        background = Color(0xFF3A2650),
        surface = Color(0xFF2E1D44),
        surfaceVariant = Color(0xFF4A3260),
        onBackground = Color(0xFFFFF4EC),
        onSurface = Color(0xFFFFF4EC),
        outline = Color(0xFF8A6CA0)
    )

    /** Indigo to magenta to orange horizon. */
    fun twilightGradientColorScheme(): ColorScheme = darkColorScheme(
        primary = Color(0xFFFFB478),
        onPrimary = Color(0xFF3A1600),
        secondary = Color(0xFFF6A0DA),
        onSecondary = Color(0xFF330A27),
        tertiary = Color(0xFF9A7BFF),
        background = Color(0xFF3A1B78),
        surface = Color(0xFF2A1260),
        surfaceVariant = Color(0xFF43237F),
        onBackground = Color(0xFFFFF2FA),
        onSurface = Color(0xFFFFF2FA),
        outline = Color(0xFF9A78D8)
    )

    /** Near-black navy, stars and a Milky Way. */
    fun starryNightColorScheme(): ColorScheme = darkColorScheme(
        primary = Color(0xFF7FB2FF),
        onPrimary = Color(0xFF04142E),
        secondary = Color(0xFFC3CCFF),
        onSecondary = Color(0xFF10163A),
        tertiary = Color(0xFFA7D6FF),
        background = Color(0xFF070B1A),
        surface = Color(0xFF0E1530),
        surfaceVariant = Color(0xFF18213F),
        onBackground = Color(0xFFE9EEFF),
        onSurface = Color(0xFFE9EEFF),
        outline = Color(0xFF3A4A7A)
    )

    // ── Utility Functions ─────────────────────────────────────

    private fun calculateWcagTextOnBackground(bgInt: Int): Int {
        val whiteContrast = calculateContrastRatio(AndroidColor.WHITE, bgInt)
        val blackContrast = calculateContrastRatio(AndroidColor.parseColor("#36322F"), bgInt)
        return if (whiteContrast >= blackContrast) AndroidColor.WHITE else AndroidColor.parseColor("#36322F")
    }

    private fun calculateContrastRatio(color1: Int, color2: Int): Double {
        val l1 = calculateLuminance(color1) + 0.05
        val l2 = calculateLuminance(color2) + 0.05
        return if (l1 > l2) l1 / l2 else l2 / l1
    }

    private fun calculateLuminance(color: Int): Double {
        val r = AndroidColor.red(color) / 255.0
        val g = AndroidColor.green(color) / 255.0
        val b = AndroidColor.blue(color) / 255.0

        val rL = if (r <= 0.03928) r / 12.92 else Math.pow((r + 0.055) / 1.055, 2.4)
        val gL = if (g <= 0.03928) g / 12.92 else Math.pow((g + 0.055) / 1.055, 2.4)
        val bL = if (b <= 0.03928) b / 12.92 else Math.pow((b + 0.055) / 1.055, 2.4)

        return 0.2126 * rL + 0.7152 * gL + 0.0722 * bL
    }

    private fun blendColors(color: Int, overlay: Int, ratio: Float): Int {
        val inverseRatio = 1f - ratio
        val r = (AndroidColor.red(color) * inverseRatio + AndroidColor.red(overlay) * ratio).toInt()
        val g = (AndroidColor.green(color) * inverseRatio + AndroidColor.green(overlay) * ratio).toInt()
        val b = (AndroidColor.blue(color) * inverseRatio + AndroidColor.blue(overlay) * ratio).toInt()
        return AndroidColor.rgb(r, g, b)
    }

    /**
     * Two vivid colours from the wallpaper at [path], used for the glass glow. Independent of the
     * "use extracted colours" choice, so the glow follows the wallpaper whenever one is set.
     * Returns null if the file can't be decoded.
     */
    fun extractGlowColors(path: String): Pair<Color, Color>? {
        return try {
            val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            android.graphics.BitmapFactory.decodeFile(path, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            while (bounds.outWidth / sample > 256 || bounds.outHeight / sample > 256) sample *= 2
            val bmp = android.graphics.BitmapFactory.decodeFile(
                path,
                android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }
            ) ?: return null
            val palette = Palette.from(bmp).maximumColorCount(24).generate()
            val first = palette.vibrantSwatch ?: palette.lightVibrantSwatch ?: palette.dominantSwatch ?: return null
            val second = listOfNotNull(
                palette.lightVibrantSwatch,
                palette.darkVibrantSwatch,
                palette.mutedSwatch,
                palette.dominantSwatch
            ).firstOrNull { it.rgb != first.rgb } ?: first
            fun lift(rgb: Int): Color {
                val hsv = FloatArray(3)
                AndroidColor.colorToHSV(rgb, hsv)
                hsv[1] = hsv[1].coerceIn(0.45f, 1f)
                hsv[2] = hsv[2].coerceIn(0.78f, 1f)
                return Color(AndroidColor.HSVToColor(hsv))
            }
            lift(first.rgb) to lift(second.rgb)
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Average brightness (0 dark .. 1 light) of the top and bottom edges of the wallpaper at [path].
     * Used to pick light or dark status-bar and navigation-bar icons. Null if it can't be decoded.
     */
    fun edgeLuminances(path: String): Pair<Float, Float>? {
        return try {
            val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            android.graphics.BitmapFactory.decodeFile(path, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            while (bounds.outWidth / sample > 160 || bounds.outHeight / sample > 160) sample *= 2
            val bmp = android.graphics.BitmapFactory.decodeFile(
                path,
                android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }
            ) ?: return null
            val strip = (bmp.height * 0.12f).toInt().coerceAtLeast(1)
            fun average(fromY: Int): Float {
                var sum = 0.0
                var count = 0
                for (y in fromY until (fromY + strip).coerceAtMost(bmp.height)) {
                    for (x in 0 until bmp.width step 2) {
                        val p = bmp.getPixel(x, y)
                        sum += (0.299 * ((p shr 16) and 0xFF) + 0.587 * ((p shr 8) and 0xFF) + 0.114 * (p and 0xFF)) / 255.0
                        count++
                    }
                }
                return if (count == 0) 0.5f else (sum / count).toFloat()
            }
            average(0) to average((bmp.height - strip).coerceAtLeast(0))
        } catch (e: Exception) {
            null
        }
    }

    fun hexToColor(hex: String): Color {
        return try {
            val parsedHex = if (hex.startsWith("#")) hex else "#$hex"
            Color(AndroidColor.parseColor(parsedHex))
        } catch (e: Exception) {
            Color(0xFF7C9885)
        }
    }

    private fun Int.toHex(): String {
        return String.format("#%06X", 0xFFFFFF and this)
    }

    /** Returns a human-readable display name for each theme preset */
    fun presetDisplayName(preset: ThemePreset): String = when (preset) {
        ThemePreset.DESERT_DAWN -> "Desert Dawn"
        ThemePreset.TWILIGHT_GRADIENT -> "Twilight Gradient"
        ThemePreset.STARRY_NIGHT -> "Starry Night"
        ThemePreset.CUSTOM_IMAGE -> "Custom Image"
        else -> DayThemes.of(preset)?.title ?: "Theme"
    }

    /** The accent colour of a theme (also its default glow). */
    fun presetPreviewColor(preset: ThemePreset): Color = when (preset) {
        ThemePreset.DESERT_DAWN -> Color(0xFFFFA36B)
        ThemePreset.TWILIGHT_GRADIENT -> Color(0xFFFF9C55)
        ThemePreset.STARRY_NIGHT -> Color(0xFF7FB2FF)
        ThemePreset.CUSTOM_IMAGE -> Color(0xFFC98A7C)
        else -> DayThemes.of(preset)?.accent ?: Color(0xFFFFA36B)
    }

    /** Sky colours, top to bottom, for theme swatches. */
    fun presetSkyColors(preset: ThemePreset): List<Color> = when (preset) {
        ThemePreset.DESERT_DAWN -> listOf(Color(0xFF2A2166), Color(0xFF5B3187), Color(0xFFD8603C))
        ThemePreset.TWILIGHT_GRADIENT -> listOf(Color(0xFF22125F), Color(0xFF7A2A80), Color(0xFFF0704A))
        ThemePreset.STARRY_NIGHT -> listOf(Color(0xFF03050C), Color(0xFF0A1330), Color(0xFF0D1F4A))
        ThemePreset.CUSTOM_IMAGE -> listOf(Color(0xFFF4EFE6), Color(0xFFE8D8C0))
        else -> DayThemes.of(preset)?.swatch ?: listOf(Color(0xFFA68BEF), Color(0xFFE9702C))
    }

    /** Returns the background color for a theme preview swatch */
    fun presetPreviewBackground(preset: ThemePreset): Color = presetSkyColors(preset).first()
}

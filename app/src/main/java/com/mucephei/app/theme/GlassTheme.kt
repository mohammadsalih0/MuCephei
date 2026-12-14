package com.mucephei.app.theme

import com.mucephei.app.data.model.ThemePreset
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.sin

/**
 * "Luminous Glass" design system.
 *
 * Philosophy: glass only reads as glass when there is light behind it. So the app gets a static,
 * hue-derived aurora backdrop (soft light blobs plus layered dune ridges), and every surface is a
 * thin pane on top of it: a translucent white/black fill, a faint top sheen, a specular rim that is
 * bright on the upper-left edge and tinted on the lower-right, and one soft coloured halo.
 *
 * Performance rules baked in: no animation, no multi-pass strokes, no blur layers. The backdrop is
 * drawn once per size change and every card is a handful of cached draw ops.
 */
@Immutable
data class GlassThemeSpec(
    val enabled: Boolean,
    val isDarkGlass: Boolean,
    val surfaceFill: Color,
    val surfaceElevatedFill: Color,
    val glowColor: Color,
    val glowSecondaryColor: Color,
    val glowIntensity: Float,
    val glowRadius: Dp,
    val borderStrokeWidth: Dp,
    val specularHighlightAlpha: Float,
    val cardCornerRadius: Dp,
    val pillCornerRadius: Dp,
    val rimAlpha: Float = 0.5f
) {
    companion object {
        val Disabled = GlassThemeSpec(
            enabled = false,
            isDarkGlass = false,
            surfaceFill = Color.Transparent,
            surfaceElevatedFill = Color.Transparent,
            glowColor = Color.Transparent,
            glowSecondaryColor = Color.Transparent,
            glowIntensity = 0f,
            glowRadius = 0.dp,
            borderStrokeWidth = 1.dp,
            specularHighlightAlpha = 0f,
            cardCornerRadius = 16.dp,
            pillCornerRadius = 24.dp
        )
    }
}

val LocalGlassTheme = staticCompositionLocalOf { GlassThemeSpec.Disabled }

fun buildGlassThemeSpec(colorScheme: ColorScheme, glassify: Boolean): GlassThemeSpec {
    if (!glassify) return GlassThemeSpec.Disabled
    val dark = colorScheme.background.luminance() < 0.5f
    return GlassThemeSpec(
        enabled = true,
        isDarkGlass = dark,
        // Dark glass is tinted dark (not white) so white text stays readable on bright skies like Blazing Noon.
        surfaceFill = if (dark) Color.Black.copy(alpha = 0.30f) else Color.White.copy(alpha = 0.46f),
        surfaceElevatedFill = Color.White.copy(alpha = if (dark) 0.16f else 0.62f),
        glowColor = colorScheme.primary,
        glowSecondaryColor = colorScheme.tertiary,
        glowIntensity = if (dark) 0.65f else 0.45f,
        glowRadius = 18.dp,
        borderStrokeWidth = 1.dp,
        specularHighlightAlpha = if (dark) 0.10f else 0.35f,
        cardCornerRadius = 22.dp,
        pillCornerRadius = 28.dp,
        rimAlpha = if (dark) 0.45f else 0.90f
    )
}

/**
 * Drop-in replacement for MaterialTheme(...). With Glassify on it also:
 *  - provides [LocalGlassTheme],
 *  - makes the Material container tokens translucent, so dialogs, menus and cards become glass
 *    without being restyled one by one,
 *  - rounds the shape scale.
 */
@Composable
fun GlassMaterialTheme(
    colorScheme: ColorScheme,
    typography: Typography,
    glassify: Boolean,
    glowOverride: Pair<Color, Color>? = null,
    content: @Composable () -> Unit
) {
    val spec = remember(colorScheme, glassify, glowOverride) {
        val base = buildGlassThemeSpec(colorScheme, glassify)
        if (glowOverride != null && base.enabled) {
            base.copy(glowColor = glowOverride.first, glowSecondaryColor = glowOverride.second)
        } else base
    }
    val scheme = remember(colorScheme, glassify) {
        if (!glassify) colorScheme else colorScheme.copy(
            surface = colorScheme.surface.copy(alpha = 0.80f),
            surfaceVariant = colorScheme.surfaceVariant.copy(alpha = 0.60f),
            surfaceContainer = colorScheme.surface.copy(alpha = 0.82f),
            surfaceContainerLow = colorScheme.surface.copy(alpha = 0.70f),
            surfaceContainerLowest = colorScheme.surface.copy(alpha = 0.60f),
            surfaceContainerHigh = colorScheme.surface.copy(alpha = 0.86f),
            surfaceContainerHighest = colorScheme.surface.copy(alpha = 0.90f)
        )
    }
    val shapes = remember(glassify) {
        if (!glassify) Shapes() else Shapes(
            extraSmall = RoundedCornerShape(10.dp),
            small = RoundedCornerShape(14.dp),
            medium = RoundedCornerShape(20.dp),
            large = RoundedCornerShape(26.dp),
            extraLarge = RoundedCornerShape(32.dp)
        )
    }
    MaterialTheme(colorScheme = scheme, typography = typography, shapes = shapes) {
        CompositionLocalProvider(LocalGlassTheme provides spec) {
            content()
        }
    }
}

/** Large, light header style ("MuCephei Notes"). */
val GlassDisplayTitle = TextStyle(
    fontFamily = SystemFontFamily,
    fontWeight = FontWeight.Light,
    fontSize = 40.sp,
    lineHeight = 44.sp,
    letterSpacing = (-0.5).sp,
    textDirection = TextDirection.Content
)

// ---------------------------------------------------------------------------------------------
// Backdrop
// ---------------------------------------------------------------------------------------------

/**
 * Static aurora behind the whole app: a vertical base gradient, three soft light blobs whose hues
 * are derived from the theme's primary colour, and two dune ridges along the bottom (the silhouette
 * from the mockups). Drawn once per size; costs nothing while scrolling.
 */
/**
 * The sky behind the whole app, one per theme. The foreground scenery (sun, stars, ridges) is drawn
 * on top by [ThemeVectorBackground]. Static: painted once per size.
 */
@Composable
fun GlassBackdrop(preset: ThemePreset, colorScheme: ColorScheme, modifier: Modifier = Modifier) {
    if (preset == ThemePreset.CUSTOM_IMAGE) {
        AuroraBackdrop(colorScheme, modifier)
        return
    }
    Box(
        modifier = modifier
            .fillMaxSize()
            .drawWithCache {
                val w = size.width
                val h = size.height
                val dayTheme = DayThemes.of(preset)
                val sky = if (dayTheme != null) Brush.verticalGradient(*dayTheme.sky.toTypedArray()) else when (preset) {
                    // Desert Dawn keeps its lavender -> rose -> ember palette, but the sky is deep where text sits
                    // (the orange tag/folder chips used to vanish against the salmon middle of the old sky) and the
                    // warm glow now lives low, behind the dunes.
                    ThemePreset.DESERT_DAWN -> Brush.verticalGradient(
                        0.00f to Color(0xFF2A2166),
                        0.26f to Color(0xFF43297F),
                        0.46f to Color(0xFF5B3187),
                        0.66f to Color(0xFF74366F),
                        0.74f to Color(0xFFAD4A5C),
                        0.80f to Color(0xFFD8603C),
                        0.86f to Color(0xFFB5421C),
                        1.00f to Color(0xFF2A1830)
                    )
                    ThemePreset.TWILIGHT_GRADIENT -> Brush.verticalGradient(
                        0.00f to Color(0xFF22125F),
                        0.28f to Color(0xFF38197E),
                        0.50f to Color(0xFF552388),
                        0.66f to Color(0xFF7A2A80),
                        0.74f to Color(0xFFB33E70),
                        0.82f to Color(0xFFF0704A),
                        0.90f to Color(0xFFFFA050),
                        1.00f to Color(0xFF1A0E40)
                    )
                    else -> Brush.verticalGradient(
                        0.00f to Color(0xFF03050C),
                        0.55f to Color(0xFF0A1330),
                        1.00f to Color(0xFF0D1F4A)
                    )
                }
                // Extra light pooled in the sky so it is not a flat ramp.
                val glows: List<Brush> = if (dayTheme != null) dayTheme.glows(w, h) else when (preset) {
                    ThemePreset.DESERT_DAWN -> listOf(
                        Brush.radialGradient(listOf(Color(0xFFFF9A52).copy(alpha = 0.45f), Color.Transparent), Offset(w * 0.5f, h * 0.88f), w * 0.60f),
                        Brush.radialGradient(listOf(Color(0xFF7A55D8).copy(alpha = 0.25f), Color.Transparent), Offset(w * 0.92f, h * 0.06f), w * 0.55f)
                    )
                    ThemePreset.TWILIGHT_GRADIENT -> listOf(
                        Brush.radialGradient(listOf(Color(0xFFFF8A3D).copy(alpha = 0.40f), Color.Transparent), Offset(w * 0.5f, h * 0.90f), w * 0.60f)
                    )
                    ThemePreset.STARRY_NIGHT -> listOf(
                        Brush.radialGradient(listOf(Color(0xFF1B3A8A).copy(alpha = 0.30f), Color.Transparent), Offset(w * 0.5f, h * 1.0f), w * 1.0f)
                    )
                    else -> emptyList()
                }
                onDrawBehind {
                    drawRect(sky)
                    glows.forEach { drawRect(it) }
                }
            }
    )
}

/** Hue-derived backdrop used when the palette comes from a custom image rather than a built-in theme. */
@Composable
fun AuroraBackdrop(colorScheme: ColorScheme, modifier: Modifier = Modifier) {
    val dark = colorScheme.background.luminance() < 0.5f
    val seed = colorScheme.primary
    val background = colorScheme.background

    Box(
        modifier = modifier
            .fillMaxSize()
            .drawWithCache {
                val w = size.width
                val h = size.height

                val hsv = FloatArray(3)
                android.graphics.Color.colorToHSV(seed.toArgb(), hsv)
                // Greys (AMOLED / white primaries) have no usable hue; fall back to violet.
                val baseHue = if (hsv[1] < 0.12f) 265f else hsv[0]
                fun tone(shift: Float, s: Float, v: Float, a: Float): Color {
                    val argb = android.graphics.Color.HSVToColor(
                        floatArrayOf((baseHue + shift + 360f) % 360f, s.coerceIn(0f, 1f), v.coerceIn(0f, 1f))
                    )
                    return Color(argb).copy(alpha = a)
                }

                val bottomTint = if (dark) tone(12f, 0.70f, 0.30f, 1f) else tone(24f, 0.30f, 1.00f, 1f)
                val base = Brush.verticalGradient(listOf(background, lerp(background, bottomTint, 0.60f)))

                val blobs = if (dark) {
                    listOf(
                        Triple(Offset(w * 0.88f, h * 0.16f), w * 0.95f, tone(0f, 0.85f, 0.95f, 0.42f)),
                        Triple(Offset(w * 0.08f, h * 0.52f), w * 0.85f, tone(58f, 0.75f, 0.85f, 0.30f)),
                        Triple(Offset(w * 0.72f, h * 0.96f), w * 1.05f, tone(-38f, 0.90f, 0.95f, 0.46f))
                    )
                } else {
                    listOf(
                        Triple(Offset(w * 0.90f, h * 0.12f), w * 0.95f, tone(8f, 0.42f, 1.00f, 0.60f)),
                        Triple(Offset(w * 0.05f, h * 0.50f), w * 0.85f, tone(62f, 0.38f, 1.00f, 0.50f)),
                        Triple(Offset(w * 0.70f, h * 0.95f), w * 1.05f, tone(-42f, 0.45f, 1.00f, 0.55f))
                    )
                }.map { (center, radius, color) ->
                    Brush.radialGradient(listOf(color, Color.Transparent), center = center, radius = radius)
                }

                fun ridge(baseY: Float, amp: Float, cycles: Float, phase: Float): Path = Path().apply {
                    moveTo(0f, h)
                    val steps = 56
                    for (i in 0..steps) {
                        val t = i / steps.toFloat()
                        val a = phase + cycles * 2f * PI.toFloat() * t
                        val y = baseY - amp * (0.55f * sin(a) + 0.28f * sin(2.3f * a + 1f) + 0.6f)
                        lineTo(w * t, y)
                    }
                    lineTo(w, h)
                    close()
                }

                val farRidge = ridge(h * 0.82f, h * 0.050f, 1.1f, 0.6f)
                val nearRidge = ridge(h * 0.90f, h * 0.055f, 0.8f, 2.4f)
                val farColor = if (dark) tone(-8f, 0.55f, 0.26f, 0.65f) else tone(14f, 0.28f, 0.95f, 0.65f)
                val nearColor = if (dark) tone(0f, 0.50f, 0.13f, 0.92f) else tone(-6f, 0.34f, 0.90f, 0.75f)

                onDrawBehind {
                    drawRect(base)
                    blobs.forEach { drawRect(it) }
                    drawPath(farRidge, farColor)
                    drawPath(nearRidge, nearColor)
                }
            }
    )
}

// ---------------------------------------------------------------------------------------------
// Glass building blocks (all cheap: cached draw ops, no animation, no multi-pass strokes)
// ---------------------------------------------------------------------------------------------

/**
 * One soft coloured halo outside the shape. Implemented as a single blurred round-rect shadow with
 * the inside clipped away, so the (translucent) card interior stays clean.
 */
fun Modifier.glassGlow(
    cornerRadius: Dp,
    color: Color,
    blur: Dp = 18.dp,
    dy: Dp = 6.dp,
    alpha: Float = 0.35f
): Modifier = this.drawWithCache {
    val r = cornerRadius.toPx()
    val w = size.width
    val h = size.height
    val hole = Path().apply { addRoundRect(RoundRect(0f, 0f, w, h, CornerRadius(r))) }
    val paint = android.graphics.Paint().apply {
        isAntiAlias = true
        this.color = android.graphics.Color.BLACK
        setShadowLayer(
            blur.toPx().coerceAtLeast(0.1f),
            0f,
            dy.toPx(),
            color.copy(alpha = alpha.coerceIn(0f, 1f)).toArgb()
        )
    }
    onDrawBehind {
        if (w <= 0f || h <= 0f) return@onDrawBehind
        clipPath(hole, ClipOp.Difference) {
            drawIntoCanvas { it.nativeCanvas.drawRoundRect(0f, 0f, w, h, r, r, paint) }
        }
    }
}

/** Specular rim: bright on the upper-left edge, fading out, then tinted on the lower-right. */
fun Modifier.glassRim(
    cornerRadius: Dp,
    strokeWidth: Dp = 1.dp,
    tint: Color,
    rimAlpha: Float = 0.5f,
    intensity: Float = 0.5f
): Modifier = this.drawWithCache {
    val r = cornerRadius.toPx()
    val sw = strokeWidth.toPx()
    val brush = Brush.linearGradient(
        colorStops = arrayOf(
            0.00f to Color.White.copy(alpha = rimAlpha),
            0.45f to Color.White.copy(alpha = rimAlpha * 0.10f),
            1.00f to tint.copy(alpha = (0.30f + 0.45f * intensity).coerceIn(0f, 1f))
        ),
        start = Offset.Zero,
        end = Offset(size.width, size.height)
    )
    onDrawBehind {
        if (size.width <= 0f || size.height <= 0f) return@onDrawBehind
        val inset = sw / 2f
        drawRoundRect(
            brush = brush,
            topLeft = Offset(inset, inset),
            size = androidx.compose.ui.geometry.Size(size.width - sw, size.height - sw),
            cornerRadius = CornerRadius((r - inset).coerceAtLeast(0f)),
            style = Stroke(width = sw)
        )
    }
}

/** Kept for call-site compatibility: halo + rim in one modifier. */
fun Modifier.glowingBorder(
    cornerRadius: Dp,
    glowColor: Color,
    glowSecondaryColor: Color,
    intensity: Float = 0.5f,
    glowRadius: Dp = 12.dp,
    strokeWidth: Dp = 1.dp
): Modifier = this
    .glassGlow(
        cornerRadius = cornerRadius,
        color = glowColor,
        blur = glowRadius,
        dy = 3.dp,
        alpha = (0.12f + 0.40f * intensity).coerceAtMost(0.8f)
    )
    .glassRim(
        cornerRadius = cornerRadius,
        strokeWidth = strokeWidth,
        tint = glowSecondaryColor.copy(alpha = 1f).let { lerp(glowColor, it, 0.35f) },
        rimAlpha = 0.5f,
        intensity = intensity
    )

/** Translucent fill + top sheen + faint bottom tint. */
fun Modifier.glassmorphicBackground(
    shape: Shape,
    fill: Color,
    specularAlpha: Float
): Modifier = this
    .background(fill, shape)
    .background(
        Brush.verticalGradient(
            0f to Color.White.copy(alpha = specularAlpha),
            0.45f to Color.Transparent,
            1f to Color.Transparent
        ),
        shape
    )

/** The standard glass card. No-op when Glassify is off (caller keeps its own look). */
@Composable
fun Modifier.glassCard(
    cornerRadius: Dp = 22.dp,
    emphasis: Float = 1f,
    tint: Color? = null
): Modifier {
    val spec = LocalGlassTheme.current
    if (!spec.enabled) return this
    val glow = tint ?: spec.glowColor
    val shape = RoundedCornerShape(cornerRadius)
    val intensity = (spec.glowIntensity * emphasis).coerceIn(0f, 1f)
    return this
        .glassGlow(
            cornerRadius = cornerRadius,
            color = glow,
            blur = spec.glowRadius,
            dy = 6.dp,
            alpha = (0.10f + 0.42f * intensity).coerceAtMost(0.8f)
        )
        .glassmorphicBackground(shape, spec.surfaceFill, spec.specularHighlightAlpha)
        .glassRim(
            cornerRadius = cornerRadius,
            strokeWidth = spec.borderStrokeWidth,
            tint = glow,
            rimAlpha = spec.rimAlpha,
            intensity = intensity
        )
}

/** Rounded glass pill for icon buttons, search fields and chips. Flat tonal fill when Glassify is off. */
@Composable
fun Modifier.glassPill(
    cornerRadius: Dp = 28.dp,
    emphasis: Float = 0.55f,
    tint: Color? = null
): Modifier {
    val spec = LocalGlassTheme.current
    val shape = RoundedCornerShape(cornerRadius)
    if (!spec.enabled) {
        return this.background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f), shape)
    }
    val glow = tint ?: spec.glowColor
    val intensity = (spec.glowIntensity * emphasis).coerceIn(0f, 1f)
    return this
        .glassGlow(
            cornerRadius = cornerRadius,
            color = glow,
            blur = spec.glowRadius * 0.55f,
            dy = 3.dp,
            alpha = (0.08f + 0.40f * intensity).coerceAtMost(0.7f)
        )
        .glassmorphicBackground(shape, spec.surfaceElevatedFill, spec.specularHighlightAlpha)
        .glassRim(
            cornerRadius = cornerRadius,
            strokeWidth = spec.borderStrokeWidth,
            tint = glow,
            rimAlpha = spec.rimAlpha,
            intensity = intensity
        )
}

/** Luminous bloom behind a circular floating button: one radial gradient, no passes. */
fun Modifier.glowingFabAura(
    color: Color,
    radius: Dp = 18.dp,
    intensity: Float = 0.6f
): Modifier = this.drawBehind {
    val base = size.minDimension / 2f
    val reach = radius.toPx() * 1.6f
    val total = base + reach
    drawCircle(
        brush = Brush.radialGradient(
            colorStops = arrayOf(
                0f to color.copy(alpha = (0.55f * intensity).coerceIn(0f, 1f)),
                (base / total) to color.copy(alpha = (0.35f * intensity).coerceIn(0f, 1f)),
                1f to Color.Transparent
            ),
            center = center,
            radius = total
        ),
        radius = total
    )
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun GlassMaterialThemePreview() {
    GlassMaterialTheme(
        colorScheme = androidx.compose.material3.darkColorScheme(),
        typography = Typography(),
        glassify = true
    ) {
        Box(modifier = Modifier.fillMaxSize())
    }
}


@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun GlassBackdropPreview() {
    GlassBackdrop(preset = ThemePreset.DESERT_DAWN, colorScheme = androidx.compose.material3.darkColorScheme())
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun AuroraBackdropPreview() {
    AuroraBackdrop(colorScheme = androidx.compose.material3.darkColorScheme())
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun GlassCardPreview() {
    Box(modifier = Modifier.fillMaxSize().glassCard())
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun GlassPillPreview() {
    Box(modifier = Modifier.fillMaxSize().glassPill())
}



@androidx.compose.ui.tooling.preview.Preview(showBackground = true, widthDp = 360, heightDp = 780)
@Composable
private fun GlassBackdropUshiroPreview() {
    GlassBackdrop(preset = ThemePreset.USHIRO, colorScheme = androidx.compose.material3.darkColorScheme())
}

package com.mucephei.app.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import com.mucephei.app.data.model.ThemePreset
import kotlin.math.cos
import kotlin.math.sin

/**
 * The "Gradient" category: calm colour themes with no scenery at all, made to stay out of the way of reading and
 * writing. Each one is a slow, low-contrast ramp with a few large soft pools of colour ("liquid") that drift very
 * gently when Animate is on. Nothing flashes, nothing is sharp, nothing has an edge the eye can catch.
 *
 * The sky ramp and one soft glow carry the look on their own (so a theme is still beautiful with Animate off, or when
 * the system has animations removed); the drifting pools sit on top and are drawn by SceneryMotion only while
 * Animate is on, otherwise they are painted once, at rest, into the cached scene.
 *
 * Every theme is dark with light text, apart from [ThemePreset.PEARL_MILK], which is pale with dark text. The pools
 * are kept dim and soft enough that body text stays above 4.5:1 anywhere on the screen.
 */
internal object GradientThemes {

    val presets = listOf(
        ThemePreset.LIQUID_JADE, ThemePreset.MIDNIGHT_INK, ThemePreset.LAVENDER_HAZE,
        ThemePreset.TIDEPOOL, ThemePreset.ROSE_SMOKE, ThemePreset.HONEY_DUSK,
        ThemePreset.SLATE_MIST, ThemePreset.OPAL_DRIFT, ThemePreset.PEARL_MILK
    )

    val themes: Map<ThemePreset, DayTheme> by lazy {
        mapOf(
            ThemePreset.LIQUID_JADE to liquidJade(),
            ThemePreset.MIDNIGHT_INK to midnightInk(),
            ThemePreset.LAVENDER_HAZE to lavenderHaze(),
            ThemePreset.TIDEPOOL to tidepool(),
            ThemePreset.ROSE_SMOKE to roseSmoke(),
            ThemePreset.HONEY_DUSK to honeyDusk(),
            ThemePreset.SLATE_MIST to slateMist(),
            ThemePreset.OPAL_DRIFT to opalDrift(),
            ThemePreset.PEARL_MILK to pearlMilk()
        )
    }

    /** Adds the drifting pools of [preset] to the motion layer (called by SceneryMotion while Animate is on). */
    fun addMotion(preset: ThemePreset, b: MotionBuilder) {
        themes // the themes register their liquid when they are built, so make sure that has happened
        val liquid = liquids[preset] ?: return
        b.custom { t -> drawLiquid(liquid, b.w, b.h, t) }
    }

    // ── The liquid ────────────────────────────────────────────────────────────────────────

    /**
     * One soft pool of colour. Position and size are fractions of the screen width/height; [dx]/[dy] are how far it
     * wanders, [speed] is in radians per second (0.10 is a lap about every minute), [phase] offsets its journey.
     */
    private class Blob(
        val color: Color,
        val x: Float, val y: Float, val r: Float, val alpha: Float,
        val dx: Float, val dy: Float, val speed: Float, val phase: Float
    )

    private class Liquid(
        val blobs: List<Blob>,
        /** A very faint broad band of light that crosses the screen once every couple of minutes. */
        val sheen: Color,
        val sheenAlpha: Float,
        /** A pool of colour low on the screen, painted into the still backdrop so it is always there. */
        val glow: Color,
        val glowAlpha: Float
    )

    private fun blob(
        color: Color, x: Float, y: Float, r: Float, alpha: Float,
        dx: Float = 0.10f, dy: Float = 0.05f, speed: Float = 0.12f, phase: Float = 0f
    ) = Blob(color, x, y, r, alpha, dx, dy, speed, phase)

    private val liquids = HashMap<ThemePreset, Liquid>()

    private fun DrawScope.drawLiquid(l: Liquid, w: Float, h: Float, t: Float) {
        for (b in l.blobs) {
            val cx = w * (b.x + b.dx * sin(t * b.speed + b.phase))
            val cy = h * (b.y + b.dy * cos(t * b.speed * 0.83f + b.phase * 1.3f))
            val r = w * b.r * (1f + 0.07f * sin(t * b.speed * 0.6f + b.phase * 2f))
            val c = Offset(cx, cy)
            // Three stops with a soft shoulder, so the pool melts into its surroundings with no visible edge.
            drawCircle(
                brush = Brush.radialGradient(
                    0.00f to b.color.copy(alpha = b.alpha),
                    0.50f to b.color.copy(alpha = b.alpha * 0.45f),
                    1.00f to Color.Transparent,
                    center = c, radius = r
                ),
                radius = r, center = c
            )
        }
        if (l.sheenAlpha > 0f) {
            val k = 0.5f + 0.5f * sin(t * 0.05f)
            val mid = w * (-0.2f + 1.4f * k)
            drawRect(
                Brush.linearGradient(
                    0.0f to Color.Transparent,
                    0.5f to l.sheen.copy(alpha = l.sheenAlpha),
                    1.0f to Color.Transparent,
                    start = Offset(mid - w * 0.55f, 0f),
                    end = Offset(mid + w * 0.55f, h * 0.6f)
                )
            )
        }
    }

    // ── Building a theme ──────────────────────────────────────────────────────────────────

    private fun theme(
        preset: ThemePreset,
        title: String,
        subtitle: String,
        accent: Color,
        scheme: ColorScheme,
        sky: List<Pair<Float, Color>>,
        liquid: Liquid
    ): DayTheme {
        liquids[preset] = liquid
        return DayTheme(
            title = title, subtitle = subtitle, accent = accent, scheme = scheme, sky = sky,
            glows = { w, h ->
                listOf(
                    Brush.radialGradient(
                        0f to liquid.glow.copy(alpha = liquid.glowAlpha),
                        1f to Color.Transparent,
                        center = Offset(w * 0.5f, h * 0.92f), radius = w * 1.05f
                    )
                )
            },
            scene = { animated ->
                val w = size.width
                val h = size.height
                // With Animate on, SceneryMotion draws the pools (starting from this same pose at t = 0).
                val draw: DrawScope.() -> Unit = { if (!animated) drawLiquid(liquid, w, h, 0f) }
                draw
            }
        )
    }

    private fun dark(
        primary: Color, secondary: Color, tertiary: Color,
        background: Color, surface: Color, surfaceVariant: Color, outline: Color
    ) = darkColorScheme(
        primary = primary, onPrimary = background,
        secondary = secondary, onSecondary = background,
        tertiary = tertiary,
        background = background, surface = surface, surfaceVariant = surfaceVariant,
        onBackground = Color(0xFFF1F5F4), onSurface = Color(0xFFF1F5F4), onSurfaceVariant = Color(0xFFC9D3D1),
        outline = outline
    )

    // ── The themes ────────────────────────────────────────────────────────────────────────

    /** Deep green liquid: emerald and teal pools with a breath of mint. */
    private fun liquidJade() = theme(
        ThemePreset.LIQUID_JADE, "Liquid Jade", "Slow green liquid",
        accent = Color(0xFF7FE3B5),
        scheme = dark(
            Color(0xFF7FE3B5), Color(0xFF8ADBD0), Color(0xFFC8F2A8),
            Color(0xFF071F18), Color(0xFF0B2E24), Color(0xFF123B30), Color(0xFF5E9C88)
        ),
        sky = listOf(
            0.00f to Color(0xFF04150F), 0.35f to Color(0xFF082A21),
            0.68f to Color(0xFF0B3A2E), 1.00f to Color(0xFF0A2F27)
        ),
        liquid = Liquid(
            blobs = listOf(
                blob(Color(0xFF1E6B4A), 0.20f, 0.12f, 0.95f, 0.40f, 0.10f, 0.04f, 0.10f, 0.0f),
                blob(Color(0xFF2FBF8F), 0.82f, 0.34f, 0.80f, 0.26f, 0.12f, 0.05f, 0.13f, 1.7f),
                blob(Color(0xFF0E8F86), 0.18f, 0.60f, 0.90f, 0.34f, 0.11f, 0.05f, 0.11f, 3.1f),
                blob(Color(0xFF7FE3B5), 0.74f, 0.82f, 0.70f, 0.14f, 0.12f, 0.04f, 0.14f, 4.4f)
            ),
            sheen = Color(0xFFBFFFE6), sheenAlpha = 0.040f,
            glow = Color(0xFF2FBF8F), glowAlpha = 0.16f
        )
    )

    /** Ink-dark blue, nearly black, with indigo and violet depths moving far below the surface. */
    private fun midnightInk() = theme(
        ThemePreset.MIDNIGHT_INK, "Midnight Ink", "Ink-blue depths",
        accent = Color(0xFF9DB8FF),
        scheme = dark(
            Color(0xFF9DB8FF), Color(0xFFB4A8F5), Color(0xFF8FD0F0),
            Color(0xFF060A1A), Color(0xFF0C1330), Color(0xFF141D44), Color(0xFF5F70B0)
        ),
        sky = listOf(
            0.00f to Color(0xFF04060F), 0.40f to Color(0xFF070B1C),
            0.72f to Color(0xFF0A1230), 1.00f to Color(0xFF060A1A)
        ),
        liquid = Liquid(
            blobs = listOf(
                blob(Color(0xFF2B3A8C), 0.25f, 0.16f, 0.95f, 0.40f, 0.10f, 0.04f, 0.10f, 0.6f),
                blob(Color(0xFF4B3A9E), 0.80f, 0.42f, 0.85f, 0.30f, 0.12f, 0.05f, 0.12f, 2.2f),
                blob(Color(0xFF1E5AA8), 0.22f, 0.70f, 0.85f, 0.28f, 0.11f, 0.05f, 0.11f, 3.7f),
                blob(Color(0xFF4FA3D9), 0.70f, 0.90f, 0.60f, 0.10f, 0.10f, 0.03f, 0.13f, 5.0f)
            ),
            sheen = Color(0xFFB8C8FF), sheenAlpha = 0.030f,
            glow = Color(0xFF3550B8), glowAlpha = 0.14f
        )
    )

    /** Violet haze: lilac and a little rose drifting through twilight purple. */
    private fun lavenderHaze() = theme(
        ThemePreset.LAVENDER_HAZE, "Lavender Haze", "Violet haze, drifting",
        accent = Color(0xFFC9B3FF),
        scheme = dark(
            Color(0xFFC9B3FF), Color(0xFFF0A8D8), Color(0xFFA8C4FF),
            Color(0xFF160D2C), Color(0xFF22143F), Color(0xFF2D1B52), Color(0xFF8B73C4)
        ),
        sky = listOf(
            0.00f to Color(0xFF140B26), 0.38f to Color(0xFF1E1040),
            0.70f to Color(0xFF2A1656), 1.00f to Color(0xFF1A0E36)
        ),
        liquid = Liquid(
            blobs = listOf(
                blob(Color(0xFF3B2C93), 0.18f, 0.14f, 0.95f, 0.40f, 0.10f, 0.04f, 0.10f, 1.0f),
                blob(Color(0xFF7B5CE0), 0.80f, 0.32f, 0.85f, 0.28f, 0.12f, 0.05f, 0.12f, 2.9f),
                blob(Color(0xFFD777B8), 0.22f, 0.62f, 0.75f, 0.18f, 0.11f, 0.05f, 0.13f, 4.1f),
                blob(Color(0xFFB79CF2), 0.76f, 0.86f, 0.70f, 0.15f, 0.12f, 0.04f, 0.11f, 0.4f)
            ),
            sheen = Color(0xFFE6D8FF), sheenAlpha = 0.035f,
            glow = Color(0xFF9A6BE8), glowAlpha = 0.15f
        )
    )

    /** Still water in a rock pool: deep blue, teal and a pale seafoam shimmer. */
    private fun tidepool() = theme(
        ThemePreset.TIDEPOOL, "Tidepool", "Still water, deep teal",
        accent = Color(0xFF7FE0E6),
        scheme = dark(
            Color(0xFF7FE0E6), Color(0xFF9CE8D0), Color(0xFF9CC8FF),
            Color(0xFF05202F), Color(0xFF09364A), Color(0xFF0F4660), Color(0xFF4F9BB0)
        ),
        sky = listOf(
            0.00f to Color(0xFF03121F), 0.34f to Color(0xFF062A40),
            0.68f to Color(0xFF08425A), 1.00f to Color(0xFF05263A)
        ),
        liquid = Liquid(
            blobs = listOf(
                blob(Color(0xFF0F5FA6), 0.22f, 0.14f, 0.95f, 0.40f, 0.10f, 0.04f, 0.11f, 2.0f),
                blob(Color(0xFF12A5A0), 0.80f, 0.36f, 0.85f, 0.30f, 0.12f, 0.05f, 0.13f, 0.5f),
                blob(Color(0xFF2FA8D8), 0.20f, 0.64f, 0.80f, 0.17f, 0.11f, 0.05f, 0.12f, 3.6f),
                blob(Color(0xFF7ADBC8), 0.72f, 0.86f, 0.65f, 0.13f, 0.12f, 0.04f, 0.14f, 5.2f)
            ),
            sheen = Color(0xFFC4F4F0), sheenAlpha = 0.040f,
            glow = Color(0xFF12A5A0), glowAlpha = 0.17f
        )
    )

    /** Dusty rose seen through smoke: plum, wine and a faint mauve. */
    private fun roseSmoke() = theme(
        ThemePreset.ROSE_SMOKE, "Rose Smoke", "Dusty rose in the air",
        accent = Color(0xFFF2A9C4),
        scheme = dark(
            Color(0xFFF2A9C4), Color(0xFFD9B0E8), Color(0xFFFFC9A8),
            Color(0xFF1C0D1A), Color(0xFF2D1529), Color(0xFF3B1E37), Color(0xFFA5708F)
        ),
        sky = listOf(
            0.00f to Color(0xFF1A0C18), 0.36f to Color(0xFF2A1226),
            0.70f to Color(0xFF3A1B34), 1.00f to Color(0xFF240F20)
        ),
        liquid = Liquid(
            blobs = listOf(
                blob(Color(0xFF7A2F7E), 0.20f, 0.14f, 0.95f, 0.42f, 0.10f, 0.04f, 0.10f, 3.3f),
                blob(Color(0xFFD4688F), 0.80f, 0.36f, 0.80f, 0.20f, 0.12f, 0.05f, 0.12f, 1.2f),
                blob(Color(0xFF8A2848), 0.22f, 0.64f, 0.85f, 0.32f, 0.11f, 0.05f, 0.11f, 4.8f),
                blob(Color(0xFFB58AC0), 0.74f, 0.86f, 0.65f, 0.13f, 0.12f, 0.04f, 0.13f, 0.2f)
            ),
            sheen = Color(0xFFFFD6E6), sheenAlpha = 0.032f,
            glow = Color(0xFFD4688F), glowAlpha = 0.14f
        )
    )

    /** Low amber light in a warm room: umber, terracotta and a little gold. */
    private fun honeyDusk() = theme(
        ThemePreset.HONEY_DUSK, "Honey Dusk", "Warm amber, low light",
        accent = Color(0xFFF5C97A),
        scheme = dark(
            Color(0xFFF5C97A), Color(0xFFF0A585), Color(0xFFD8D79A),
            Color(0xFF1D1109), Color(0xFF2E1C0F), Color(0xFF3B2614), Color(0xFFA8844F)
        ),
        sky = listOf(
            0.00f to Color(0xFF1A0F08), 0.36f to Color(0xFF2B1A0D),
            0.70f to Color(0xFF3A2412), 1.00f to Color(0xFF24140A)
        ),
        liquid = Liquid(
            blobs = listOf(
                blob(Color(0xFF7A4520), 0.22f, 0.14f, 0.95f, 0.42f, 0.10f, 0.04f, 0.10f, 0.9f),
                blob(Color(0xFFC2603A), 0.80f, 0.38f, 0.80f, 0.26f, 0.12f, 0.05f, 0.12f, 2.6f),
                blob(Color(0xFFE0A040), 0.20f, 0.66f, 0.75f, 0.16f, 0.11f, 0.05f, 0.13f, 4.0f),
                blob(Color(0xFFF2C46D), 0.74f, 0.88f, 0.60f, 0.09f, 0.12f, 0.04f, 0.14f, 5.5f)
            ),
            sheen = Color(0xFFFFE6B8), sheenAlpha = 0.030f,
            glow = Color(0xFFE0A040), glowAlpha = 0.13f
        )
    )

    /** Almost monochrome: a quiet blue-grey with two shades of mist. The least colourful of the set. */
    private fun slateMist() = theme(
        ThemePreset.SLATE_MIST, "Slate Mist", "Quiet blue-grey",
        accent = Color(0xFFA9C1D9),
        scheme = dark(
            Color(0xFFA9C1D9), Color(0xFFB9C7D6), Color(0xFF9FD0D0),
            Color(0xFF0E141B), Color(0xFF18212B), Color(0xFF212D3A), Color(0xFF6F879D)
        ),
        sky = listOf(
            0.00f to Color(0xFF0B1016), 0.38f to Color(0xFF141C26),
            0.72f to Color(0xFF1D2834), 1.00f to Color(0xFF111820)
        ),
        liquid = Liquid(
            blobs = listOf(
                blob(Color(0xFF3E566E), 0.24f, 0.16f, 0.95f, 0.40f, 0.10f, 0.04f, 0.09f, 1.4f),
                blob(Color(0xFF5C7A99), 0.80f, 0.45f, 0.85f, 0.26f, 0.11f, 0.05f, 0.11f, 3.0f),
                blob(Color(0xFF9FB6CC), 0.30f, 0.80f, 0.75f, 0.09f, 0.12f, 0.04f, 0.12f, 4.6f)
            ),
            sheen = Color(0xFFD6E4F2), sheenAlpha = 0.028f,
            glow = Color(0xFF5C7A99), glowAlpha = 0.12f
        )
    )

    /** The most colourful of the set, and still quiet: five soft colours turning slowly like the inside of an opal. */
    private fun opalDrift() = theme(
        ThemePreset.OPAL_DRIFT, "Opal Drift", "Soft colours, like opal",
        accent = Color(0xFFA8E6D8),
        scheme = dark(
            Color(0xFFA8E6D8), Color(0xFFC4B2F5), Color(0xFFF5C0AE),
            Color(0xFF0A1E26), Color(0xFF112C37), Color(0xFF19384A), Color(0xFF5D9AA6)
        ),
        sky = listOf(
            0.00f to Color(0xFF071A1E), 0.36f to Color(0xFF0E2430),
            0.70f to Color(0xFF16253F), 1.00f to Color(0xFF0C1F26)
        ),
        liquid = Liquid(
            blobs = listOf(
                blob(Color(0xFF167F86), 0.20f, 0.14f, 0.90f, 0.34f, 0.10f, 0.04f, 0.10f, 0.3f),
                blob(Color(0xFF9A7FE0), 0.82f, 0.30f, 0.75f, 0.22f, 0.12f, 0.05f, 0.12f, 2.1f),
                blob(Color(0xFF4FA6D8), 0.18f, 0.54f, 0.75f, 0.20f, 0.11f, 0.05f, 0.13f, 3.5f),
                blob(Color(0xFF54D1B0), 0.80f, 0.72f, 0.70f, 0.16f, 0.12f, 0.05f, 0.11f, 4.9f),
                blob(Color(0xFFF0A58C), 0.32f, 0.92f, 0.60f, 0.11f, 0.12f, 0.03f, 0.14f, 6.0f)
            ),
            sheen = Color(0xFFE0F4F0), sheenAlpha = 0.035f,
            glow = Color(0xFF9A7FE0), glowAlpha = 0.12f
        )
    )

    /** The one light theme: pale lavender, sky and peach, like milk in water. Dark text. */
    private fun pearlMilk() = theme(
        ThemePreset.PEARL_MILK, "Pearl Milk", "Pale and milky, dark text",
        accent = Color(0xFF5B4BB5),
        scheme = lightColorScheme(
            primary = Color(0xFF5B4BB5), onPrimary = Color.White,
            secondary = Color(0xFF2E6F95), onSecondary = Color.White,
            tertiary = Color(0xFFA4506B),
            background = Color(0xFFF1EEF8), surface = Color(0xFFFAF8FD), surfaceVariant = Color(0xFFE6E1F2),
            onBackground = Color(0xFF1B1726), onSurface = Color(0xFF1B1726), onSurfaceVariant = Color(0xFF3F3A55),
            outline = Color(0xFF7C7596)
        ),
        sky = listOf(
            0.00f to Color(0xFFEDE9F7), 0.35f to Color(0xFFF4F1FA),
            0.70f to Color(0xFFFAF3F0), 1.00f to Color(0xFFE9F1F8)
        ),
        liquid = Liquid(
            blobs = listOf(
                blob(Color(0xFFC9B8F0), 0.20f, 0.14f, 0.95f, 0.45f, 0.10f, 0.04f, 0.10f, 0.8f),
                blob(Color(0xFFB5D3F2), 0.82f, 0.36f, 0.85f, 0.45f, 0.12f, 0.05f, 0.12f, 2.4f),
                blob(Color(0xFFF7D3C4), 0.22f, 0.64f, 0.85f, 0.45f, 0.11f, 0.05f, 0.11f, 3.9f),
                blob(Color(0xFFCFEBDD), 0.78f, 0.88f, 0.70f, 0.35f, 0.12f, 0.04f, 0.13f, 5.3f)
            ),
            sheen = Color.White, sheenAlpha = 0.25f,
            glow = Color.White, glowAlpha = 0.55f
        )
    )
}

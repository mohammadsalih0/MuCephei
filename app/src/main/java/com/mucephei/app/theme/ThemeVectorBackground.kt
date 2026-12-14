package com.mucephei.app.theme

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import com.mucephei.app.data.model.ThemePreset
import java.util.Random
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/**
 * The foreground scenery of each theme: the sun of Blazing Noon, the stars and Milky Way of
 * Starry Night, and the layered dune / mountain silhouettes that every theme sits on.
 *
 * It draws on top of the sky gradient ([GlassBackdrop]) and underneath the app. Everything is
 * built once per size and replayed from a cached display list, so it costs nothing while
 * scrolling and nothing animates.
 *
 * [vectorOpacity] and [accentColor] are kept for source compatibility with older callers; the
 * scenery always renders at full strength. Hide it with [visible] = false (Settings > Scenery).
 */
@Composable
fun ThemeVectorBackground(
    preset: ThemePreset,
    accentColor: Color = Color.Unspecified,
    vectorOpacity: Float = 1f,
    visible: Boolean = true,
    /** Moves the scenery (see SceneryMotion). Off by default; while off, none of the animation code or data exists. */
    animate: Boolean = false,
    modifier: Modifier = Modifier
) {
    if (!visible || preset == ThemePreset.CUSTOM_IMAGE) return
    Box(
        modifier = modifier
            .fillMaxSize()
            // own render layer: redraws elsewhere (animated layer, scrolling content) never re-record this scene.
            // Ushiro's scene is thousands of draw calls (chalk, grain, film), so it is also kept as a finished texture:
            // each frame then costs one textured rectangle instead of a replay of every call.
            .graphicsLayer(
                compositingStrategy = if (preset == ThemePreset.USHIRO) CompositingStrategy.Offscreen else CompositingStrategy.Auto
            )
            .drawWithCache {
                val scene = buildScene(preset, animate)
                onDrawBehind { scene(this) }
            }
    )
    if (animate) ThemeSceneryMotion(preset)
}

/** Stars for the older themes, packed as x, y, radius, alpha per star. */
internal fun CacheDrawScope.makeStarsLite(w: Float, h: Float, dp: Float, seed: Long, count: Int, maxY: Float): FloatArray {
    val rnd = Random(seed)
    val out = FloatArray(count * 4)
    for (i in 0 until count) {
        out[i * 4] = rnd.nextFloat() * w
        out[i * 4 + 1] = rnd.nextFloat().pow(1.3f) * h * maxY
        out[i * 4 + 2] = (0.5f + rnd.nextFloat()) * dp
        out[i * 4 + 3] = 0.30f + rnd.nextFloat() * 0.60f
    }
    return out
}

internal fun ridgePath(
    w: Float,
    h: Float,
    baseY: Float,
    amp: Float,
    cycles: Float,
    phase: Float,
    jagged: Boolean,
    seed: Long = 1L
): Path {
    val path = Path()
    path.moveTo(0f, h)
    val steps = if (jagged) 30 else 64
    val rnd = Random(seed)
    for (i in 0..steps) {
        val t = i / steps.toFloat()
        val a = phase + cycles * 2f * PI.toFloat() * t
        val smooth = 0.55f * sin(a) + 0.28f * sin(2.3f * a + 1f) + 0.6f
        val y = if (jagged) {
            baseY - amp * (0.35f * smooth + 0.65f * rnd.nextFloat())
        } else {
            baseY - amp * smooth
        }
        path.lineTo(w * t, y)
    }
    path.lineTo(w, h)
    path.close()
    return path
}

private fun CacheDrawScope.buildScene(preset: ThemePreset, animated: Boolean): DrawScope.() -> Unit {
    val w = size.width
    val h = size.height
    val dp1 = density

    return when (preset) {
        ThemePreset.DESERT_DAWN -> {
            val farthest = ridgePath(w, h, h * 0.78f, h * 0.035f, 2.0f, 1.3f, false)
            val far = ridgePath(w, h, h * 0.835f, h * 0.050f, 0.9f, 0.6f, false)
            val mid = ridgePath(w, h, h * 0.89f, h * 0.045f, 1.2f, 2.0f, false)
            val near = ridgePath(w, h, h * 0.94f, h * 0.038f, 0.8f, 4.1f, false)
            val stars = makeStarsLite(w, h, dp1, 52L, 40, 0.40f)
            val draw: DrawScope.() -> Unit = {
                if (!animated) for (i in stars.indices step 4) drawCircle(Color(0xFFFFE6D0).copy(alpha = stars[i + 3]), stars[i + 2], Offset(stars[i], stars[i + 1]))
                drawPath(farthest, Color(0xFF8A4A5E).copy(alpha = 0.55f))
                drawPath(far, Color(0xFF7E3F2F))
                drawPath(mid, Color(0xFF3B2142))
                drawPath(near, Color(0xFF14152B))
            }
            draw
        }

        ThemePreset.TWILIGHT_GRADIENT -> {
            val horizon = Brush.radialGradient(
                colors = listOf(Color(0xFFFFB04D).copy(alpha = 0.60f), Color.Transparent),
                center = Offset(w * 0.5f, h * 0.90f),
                radius = w * 0.75f
            )
            val farthest = ridgePath(w, h, h * 0.77f, h * 0.045f, 2.1f, 0.4f, true, 3L)
            val far = ridgePath(w, h, h * 0.82f, h * 0.075f, 1.3f, 0.9f, true, 5L)
            val mid = ridgePath(w, h, h * 0.875f, h * 0.058f, 1.0f, 2.6f, true, 17L)
            val near = ridgePath(w, h, h * 0.94f, h * 0.042f, 0.9f, 4.4f, false)
            val stars = makeStarsLite(w, h, dp1, 58L, 44, 0.42f)
            val draw: DrawScope.() -> Unit = {
                drawRect(horizon)
                if (!animated) for (i in stars.indices step 4) drawCircle(Color.White.copy(alpha = stars[i + 3]), stars[i + 2], Offset(stars[i], stars[i + 1]))
                drawPath(farthest, Color(0xFF7A3A9A).copy(alpha = 0.55f))
                drawPath(far, Color(0xFF5B2A8F).copy(alpha = 0.95f))
                drawPath(mid, Color(0xFF2E1560))
                drawPath(near, Color(0xFF150A33))
            }
            draw
        }

        ThemePreset.STARRY_NIGHT -> {
            val rnd = Random(2026L)

            // Scattered stars, thinning out toward the horizon.
            val starCount = 230
            val sx = FloatArray(starCount)
            val sy = FloatArray(starCount)
            val sr = FloatArray(starCount)
            val sa = FloatArray(starCount)
            for (i in 0 until starCount) {
                sx[i] = rnd.nextFloat() * w
                sy[i] = rnd.nextFloat().pow(1.4f) * h * 0.78f
                sr[i] = (0.5f + rnd.nextFloat() * 1.1f) * dp1
                sa[i] = 0.35f + rnd.nextFloat() * 0.65f
            }

            // Fainter dust along a diagonal band: the Milky Way.
            val dustCount = 170
            val dx = FloatArray(dustCount)
            val dy = FloatArray(dustCount)
            val da = FloatArray(dustCount)
            for (i in 0 until dustCount) {
                val t = rnd.nextFloat()
                val spread = (rnd.nextFloat() + rnd.nextFloat() + rnd.nextFloat() - 1.5f) * h * 0.09f
                dx[i] = w * (0.95f - 0.90f * t) + spread * 0.4f
                dy[i] = h * (0.05f + 0.45f * t) + spread * 0.9f
                da[i] = 0.18f + rnd.nextFloat() * 0.40f
            }
            val bandGlow = Array(6) { i ->
                val t = i / 5f
                Brush.radialGradient(
                    colors = listOf(Color(0xFFB8C8FF).copy(alpha = 0.16f), Color.Transparent),
                    center = Offset(w * (0.95f - 0.90f * t), h * (0.05f + 0.45f * t)),
                    radius = h * 0.20f
                ) to Offset(w * (0.95f - 0.90f * t), h * (0.05f + 0.45f * t))
            }
            val sparkles = Array(10) {
                Offset(rnd.nextFloat() * w, rnd.nextFloat() * h * 0.55f)
            }

            val farthest = ridgePath(w, h, h * 0.79f, h * 0.035f, 2.2f, 2.4f, true, 29L)
            val far = ridgePath(w, h, h * 0.85f, h * 0.050f, 1.4f, 1.1f, true, 31L)
            val near = ridgePath(w, h, h * 0.93f, h * 0.040f, 0.9f, 3.3f, false)
            val horizon = Brush.radialGradient(
                colors = listOf(Color(0xFF2A4FA8).copy(alpha = 0.28f), Color.Transparent),
                center = Offset(w * 0.5f, h * 0.86f),
                radius = w * 0.9f
            )

            val draw: DrawScope.() -> Unit = {
                bandGlow.forEach { (brush, center) -> drawCircle(brush = brush, radius = h * 0.20f, center = center) }
                drawRect(horizon)
                for (i in 0 until dustCount) {
                    drawCircle(Color(0xFFDCE4FF).copy(alpha = da[i]), radius = 0.7f * dp1, center = Offset(dx[i], dy[i]))
                }
                if (!animated) for (i in 0 until starCount) {
                    drawCircle(Color.White.copy(alpha = sa[i]), radius = sr[i], center = Offset(sx[i], sy[i]))
                }
                if (!animated) sparkles.forEach { p ->
                    val arm = 5f * dp1
                    drawLine(Color.White.copy(alpha = 0.75f), Offset(p.x - arm, p.y), Offset(p.x + arm, p.y), 1f * dp1, StrokeCap.Round)
                    drawLine(Color.White.copy(alpha = 0.75f), Offset(p.x, p.y - arm), Offset(p.x, p.y + arm), 1f * dp1, StrokeCap.Round)
                    drawCircle(Color.White, radius = 1.6f * dp1, center = p)
                }
                drawPath(farthest, Color(0xFF111A36).copy(alpha = 0.80f))
                drawPath(far, Color(0xFF0B1226))
                drawPath(near, Color(0xFF04060D))
            }
            draw
        }

        ThemePreset.CUSTOM_IMAGE -> {
            val none: DrawScope.() -> Unit = {}
            none
        }

        else -> {
            val none: DrawScope.() -> Unit = {}
            val day = DayThemes.of(preset)
            if (day != null) day.scene(this, animated) else none
        }
    }
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun ThemeVectorBackgroundPreview() {
    ThemeVectorBackground(preset = ThemePreset.DESERT_DAWN)
}


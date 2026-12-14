package com.mucephei.app.theme

import android.content.Context
import android.content.ContextWrapper
import android.provider.Settings
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.mucephei.app.data.model.ThemePreset
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/**
 * The "Animate" switch for the scenery. It is off by default and lives in the theme preferences.
 * Nothing here is created until it is turned on.
 */
object SceneryAnimation {
    var enabled by mutableStateOf(false)
        private set

    fun load(prefs: ThemePreferences) {
        enabled = prefs.animateScenery
    }

    fun set(prefs: ThemePreferences, on: Boolean) {
        prefs.animateScenery = on
        enabled = on
    }
}

/**
 * Draws the moving parts of a theme (twinkling stars, drifting clouds, falling petals and snow, rippling water,
 * waving northern lights...) on top of the still scenery.
 *
 * This composable is only entered when Animate is on, so with it off there is no clock, no particle data and no
 * drawing work at all. When on it runs at about 30 frames a second, only while the app is visible, and not at all
 * if the system's "remove animations" setting is on. The clock is read while drawing, so a tick never recomposes
 * anything.
 */
@Composable
internal fun ThemeSceneryMotion(preset: ThemePreset) {
    val context = LocalContext.current
    if (systemAnimationsOff(context)) return
    val clock = remember { mutableLongStateOf(0L) }
    // The Activity is the lifecycle owner; animate only while it is visible (started).
    val lifecycleOwner = remember(context) { findLifecycleOwner(context) }
    LaunchedEffect(lifecycleOwner) {
        var start = -1L
        var last = 0L
        val tick: suspend () -> Unit = {
            while (true) {
                androidx.compose.runtime.withFrameNanos { now ->
                    if (start < 0L) start = now
                    if (now - last >= 32_000_000L) {
                        last = now
                        clock.longValue = now - start
                    }
                }
            }
        }
        if (lifecycleOwner != null) lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { tick() } else tick()
    }
    Box(
        Modifier
            .fillMaxSize()
            // own render layer: each ~30 fps tick re-records only the moving parts, not everything beneath them
            .graphicsLayer()
            .drawWithCache {
                val motion = buildMotion(preset, size.width, size.height, density)
                onDrawBehind { motion?.draw(this, clock.longValue / 1_000_000_000f) }
            }
    )
}

private fun findLifecycleOwner(context: Context): LifecycleOwner? {
    var c: Context? = context
    while (c is ContextWrapper) {
        if (c is LifecycleOwner) return c
        c = c.baseContext
    }
    return null
}

private fun systemAnimationsOff(context: Context): Boolean = try {
    Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
} catch (_: Exception) {
    false
}

internal class SceneMotion(private val layers: List<DrawScope.(Float) -> Unit>) {
    fun draw(scope: DrawScope, t: Float) {
        for (layer in layers) scope.layer(t)
    }
}

/** Small building blocks; each adds one layer and keeps its own particle arrays. */
internal class MotionBuilder(val w: Float, val h: Float, val dp: Float) {
    private val layers = ArrayList<DrawScope.(Float) -> Unit>()

    fun custom(block: DrawScope.(Float) -> Unit) { layers.add(block) }
    fun build() = SceneMotion(layers)

    /** Stars that twinkle. */
    fun stars(count: Int, maxY: Float, seed: Long, tint: Color = Color.White) {
        val rnd = Random(seed)
        val x = FloatArray(count) { rnd.nextFloat() * w }
        val y = FloatArray(count) { rnd.nextFloat().pow(1.3f) * h * maxY }
        val r = FloatArray(count) { (0.5f + rnd.nextFloat()) * dp }
        val ph = FloatArray(count) { rnd.nextFloat() * 6.283f }
        val fq = FloatArray(count) { 0.6f + rnd.nextFloat() * 1.6f }
        val base = FloatArray(count) { 0.25f + rnd.nextFloat() * 0.45f }
        layers.add { t ->
            for (i in 0 until count) {
                val a = (base[i] + 0.45f * (0.5f + 0.5f * sin(t * fq[i] + ph[i]))).coerceIn(0f, 1f)
                drawCircle(tint.copy(alpha = a), r[i], Offset(x[i], y[i]))
            }
        }
    }

    /** Soft clouds drifting sideways and wrapping around. */
    fun clouds(count: Int, y0: Float, y1: Float, seed: Long, color: Color, alpha: Float, speed: Float, sizeW: Float = 0.10f) {
        val rnd = Random(seed)
        val cx = FloatArray(count) { rnd.nextFloat() * w }
        val cy = FloatArray(count) { h * (y0 + rnd.nextFloat() * (y1 - y0)) }
        val sz = FloatArray(count) { w * sizeW * (0.7f + rnd.nextFloat() * 0.8f) }
        val sp = FloatArray(count) { w * speed * (0.6f + rnd.nextFloat() * 0.8f) }
        val span = w * 1.6f
        layers.add { t ->
            val c = color.copy(alpha = alpha)
            for (i in 0 until count) {
                val x = ((cx[i] + t * sp[i]) % span + span) % span - w * 0.3f
                val s = sz[i]
                drawOval(c, Offset(x - s * 1.2f, cy[i] - s * 0.18f), Size(s * 2.4f, s * 0.36f))
                drawCircle(c, s * 0.38f, Offset(x - s * 0.45f, cy[i] - s * 0.22f))
                drawCircle(c, s * 0.52f, Offset(x + s * 0.05f, cy[i] - s * 0.34f))
                drawCircle(c, s * 0.34f, Offset(x + s * 0.62f, cy[i] - s * 0.20f))
            }
        }
    }

    /** Petals, snow or leaves falling with a gentle sway. [fallSpeed] is screens per second. */
    fun falling(count: Int, seed: Long, color: Color, sizeDp: Float, fallSpeed: Float, sway: Float, petal: Boolean, y0: Float = -0.05f, y1: Float = 1.0f) {
        val rnd = Random(seed)
        val px = FloatArray(count) { rnd.nextFloat() * w }
        val py = FloatArray(count) { rnd.nextFloat() }
        val ps = FloatArray(count) { 0.6f + rnd.nextFloat() * 0.8f }
        val ph = FloatArray(count) { rnd.nextFloat() * 6.283f }
        layers.add { t ->
            for (i in 0 until count) {
                val prog = (py[i] + t * fallSpeed * ps[i]) % 1f
                val y = h * (y0 + prog * (y1 - y0))
                val x = px[i] + sin(t * 0.9f * ps[i] + ph[i]) * sway * dp * 10f
                val s = sizeDp * dp * ps[i]
                if (petal) {
                    rotate(t * 40f * ps[i] + ph[i] * 57f, Offset(x, y)) {
                        drawOval(color.copy(alpha = 0.85f), Offset(x - s, y - s * 0.55f), Size(s * 2f, s * 1.1f))
                    }
                } else {
                    drawCircle(color.copy(alpha = 0.45f + 0.4f * (ps[i] - 0.6f) / 0.8f), s * 0.5f, Offset(x, y))
                }
            }
        }
    }

    /** Rings spreading on water. */
    fun ripples(cx: Float, cy: Float, rx: Float, ry: Float, seed: Long, color: Color, count: Int = 4) {
        val rnd = Random(seed)
        val ox = FloatArray(count) { cx + (rnd.nextFloat() - 0.5f) * rx * 2f }
        val oy = FloatArray(count) { cy + (rnd.nextFloat() - 0.5f) * ry * 2f }
        val ph = FloatArray(count) { rnd.nextFloat() }
        layers.add { t ->
            for (i in 0 until count) {
                val p = (t * 0.22f + ph[i]) % 1f
                val r = (6f + 34f * p) * dp
                drawOval(
                    color.copy(alpha = 0.40f * (1f - p)),
                    Offset(ox[i] - r, oy[i] - r * 0.28f), Size(r * 2f, r * 0.56f),
                    style = Stroke(1.2f * dp)
                )
            }
        }
    }

    /** Short bright dashes on water that slide and fade. */
    fun shimmer(y0: Float, y1: Float, count: Int, seed: Long, color: Color, x0: Float = 0f, x1: Float = 1f) {
        val rnd = Random(seed)
        val x = FloatArray(count) { w * (x0 + rnd.nextFloat() * (x1 - x0)) }
        val y = FloatArray(count) { h * (y0 + rnd.nextFloat() * (y1 - y0)) }
        val len = FloatArray(count) { (8f + rnd.nextFloat() * 20f) * dp }
        val ph = FloatArray(count) { rnd.nextFloat() * 6.283f }
        layers.add { t ->
            for (i in 0 until count) {
                val a = 0.5f * (0.5f + 0.5f * sin(t * 1.3f + ph[i]))
                val dx = sin(t * 0.4f + ph[i]) * 6f * dp
                drawLine(color.copy(alpha = a), Offset(x[i] + dx, y[i]), Offset(x[i] + dx + len[i], y[i]), 1.3f * dp, StrokeCap.Round)
            }
        }
    }

    /** Birds crossing the sky, wings flapping. */
    fun birds(count: Int, y0: Float, y1: Float, seed: Long, color: Color, speed: Float) {
        val rnd = Random(seed)
        val bx = FloatArray(count) { rnd.nextFloat() }
        val by = FloatArray(count) { h * (y0 + rnd.nextFloat() * (y1 - y0)) }
        val bs = FloatArray(count) { (5f + rnd.nextFloat() * 5f) * dp }
        val bp = FloatArray(count) { rnd.nextFloat() * 6.283f }
        val stroke = Stroke(width = 1.5f * dp, cap = StrokeCap.Round)
        val l = Path()
        val r = Path()
        layers.add { t ->
            for (i in 0 until count) {
                val x = ((bx[i] + t * speed * (0.8f + 0.1f * i)) % 1.2f) * w - w * 0.1f
                val y = by[i] + sin(t * 0.7f + bp[i]) * 8f * dp
                val flap = sin(t * 7f + bp[i]) * 0.5f
                val s = bs[i]
                l.rewind()
                l.moveTo(x - s, y - s * (0.25f + flap)); l.quadraticBezierTo(x - s * 0.5f, y - s * (0.55f + flap), x, y)
                r.rewind()
                r.moveTo(x, y); r.quadraticBezierTo(x + s * 0.5f, y - s * (0.55f + flap), x + s, y - s * (0.25f + flap))
                drawPath(l, color, style = stroke)
                drawPath(r, color, style = stroke)
            }
        }
    }

    /** A glow that slowly breathes. */
    fun pulse(center: Offset, radius: Float, color: Color, alpha: Float, period: Float = 8f) {
        layers.add { t ->
            val k = 0.5f + 0.5f * sin(t * 6.283f / period)
            drawCircle(
                Brush.radialGradient(listOf(color.copy(alpha = alpha * (0.45f + 0.55f * k)), Color.Transparent), center, radius),
                radius, center
            )
        }
    }

    /** A wisp of chimney smoke. */
    fun smoke(base: Offset, color: Color, puffs: Int = 6, rise: Float = 60f) {
        layers.add { t ->
            for (i in 0 until puffs) {
                val p = (t * 0.12f + i / puffs.toFloat()) % 1f
                val x = base.x + sin(t * 0.8f + i) * 5f * dp * p + p * 14f * dp
                val y = base.y - p * rise * dp
                drawCircle(color.copy(alpha = 0.35f * (1f - p)), (2f + 7f * p) * dp, Offset(x, y))
            }
        }
    }

    /** A shooting star every few seconds. */
    fun meteors(seed: Long, period: Float = 9f) {
        layers.add { t ->
            val n = (t / period).toInt()
            val p = (t % period) / 1.4f
            if (p < 1f) {
                val rnd = Random(seed + n)
                val sx = w * (0.25f + rnd.nextFloat() * 0.7f)
                val sy = h * (0.04f + rnd.nextFloat() * 0.25f)
                val dx = -w * 0.25f
                val dy = h * 0.07f
                val hx = sx + dx * p
                val hy = sy + dy * p
                val tail = Offset(hx - dx * 0.35f, hy - dy * 0.35f)
                drawLine(
                    Brush.linearGradient(listOf(Color.Transparent, Color.White), tail, Offset(hx, hy)),
                    tail, Offset(hx, hy), strokeWidth = 1.6f * dp, cap = StrokeCap.Round, alpha = 1f - p * 0.6f
                )
            }
        }
    }

    /** Fireflies that wander in slow loops and glow on and off, each on its own rhythm. */
    fun fireflies(count: Int, y0: Float, y1: Float, seed: Long, color: Color) {
        val rnd = Random(seed)
        val cx = FloatArray(count) { w * (0.03f + rnd.nextFloat() * 0.94f) }
        val cy = FloatArray(count) { h * (y0 + rnd.nextFloat() * (y1 - y0)) }
        val rx = FloatArray(count) { (14f + rnd.nextFloat() * 36f) * dp }
        val ry = FloatArray(count) { (8f + rnd.nextFloat() * 22f) * dp }
        val sp = FloatArray(count) { 0.12f + rnd.nextFloat() * 0.25f }
        val ph = FloatArray(count) { rnd.nextFloat() * 6.283f }
        val fq = FloatArray(count) { 0.35f + rnd.nextFloat() * 0.65f }
        val sz = FloatArray(count) { (1.6f + rnd.nextFloat() * 1.6f) * dp }
        // one glow brush per firefly, built once at the origin; each frame only moves and fades it
        val glow = Array(count) { Brush.radialGradient(listOf(color, Color.Transparent), Offset.Zero, sz[it] * 6f) }
        layers.add { t ->
            for (i in 0 until count) {
                val x = cx[i] + sin(t * sp[i] + ph[i]) * rx[i]
                val y = cy[i] + sin(t * sp[i] * 1.7f + ph[i] * 2f) * ry[i]
                // glow in short pulses: mostly dim, bright for a moment
                val g = (0.5f + 0.5f * sin(t * fq[i] * 2.4f + ph[i])).pow(3f)
                if (g > 0.03f) {
                    val c = Offset(x, y)
                    translate(x, y) { drawCircle(glow[i], sz[i] * 6f, Offset.Zero, alpha = 0.55f * g) }
                    drawCircle(Color(0xFFF6FFB0).copy(alpha = (0.35f + 0.65f * g)), sz[i] * 0.55f, c)
                }
            }
        }
    }

    /** Lights that blink on and off (aircraft warning lights, a doorway). */
    fun blink(points: List<Offset>, color: Color, radiusDp: Float, period: Float, seed: Long) {
        val rnd = Random(seed)
        val ph = FloatArray(points.size) { rnd.nextFloat() * period }
        layers.add { t ->
            for (i in points.indices) {
                val k = ((t + ph[i]) % period) / period
                drawCircle(color.copy(alpha = if (k < 0.5f) 0.9f else 0.15f), radiusDp * dp, points[i])
            }
        }
    }

    /** Grains of sand carried along the ground. */
    fun drift(count: Int, y0: Float, y1: Float, seed: Long, color: Color, speed: Float) {
        val rnd = Random(seed)
        val x = FloatArray(count) { rnd.nextFloat() }
        val y = FloatArray(count) { h * (y0 + rnd.nextFloat() * (y1 - y0)) }
        val sp = FloatArray(count) { speed * (0.6f + rnd.nextFloat() * 0.8f) }
        layers.add { t ->
            for (i in 0 until count) {
                val px = ((x[i] + t * sp[i]) % 1f) * w
                drawCircle(color.copy(alpha = 0.28f), 1.1f * dp, Offset(px, y[i] + sin(t + i) * 2f * dp))
            }
        }
    }
}

/** The moving layers for each theme, or null when a theme has none. */
internal fun buildMotion(preset: ThemePreset, w: Float, h: Float, dp: Float): SceneMotion? {
    val b = MotionBuilder(w, h, dp)
    when (preset) {
        ThemePreset.DESERT_DAWN -> {
            b.stars(40, 0.40f, 52L, Color(0xFFFFE6D0))
            b.clouds(3, 0.12f, 0.40f, 5L, Color(0xFFE8B8D8), 0.10f, 0.004f)
            b.pulse(Offset(w * 0.5f, h * 0.88f), w * 0.6f, Color(0xFFFF9A52), 0.20f, 9f)
        }
        ThemePreset.TWILIGHT_GRADIENT -> {
            b.stars(44, 0.42f, 58L)
            b.clouds(3, 0.18f, 0.50f, 6L, Color(0xFFC060B0), 0.10f, 0.005f)
            b.pulse(Offset(w * 0.5f, h * 0.90f), w * 0.6f, Color(0xFFFF8A3D), 0.18f, 10f)
        }
        ThemePreset.STARRY_NIGHT -> {
            b.stars(230, 0.78f, 2026L)
            b.meteors(77L)
        }
        ThemePreset.SUNRISE -> {
            b.clouds(5, 0.14f, 0.52f, 7L, Color(0xFFFFF6F0), 0.38f, 0.006f)
            b.birds(5, 0.28f, 0.55f, 9L, Color.White.copy(alpha = 0.85f), 0.018f)
            b.pulse(Offset(w * 0.5f, h * 0.835f), w * 0.42f, Color.White, 0.30f, 7f)
            b.custom { t ->
                // faint rays swinging slowly around the rising sun
                val sun = Offset(w * 0.5f, h * 0.835f)
                for (k in 0 until 9) {
                    val a = (-165f + k * 18f + sin(t * 0.25f + k) * 4f) * PI.toFloat() / 180f
                    drawLine(
                        Color.White.copy(alpha = 0.05f), Offset(sun.x + cos(a) * w * 0.07f, sun.y + sin(a) * w * 0.07f),
                        Offset(sun.x + cos(a) * w * 0.95f, sun.y + sin(a) * w * 0.95f), 10f * dp, StrokeCap.Round
                    )
                }
            }
        }
        ThemePreset.SUNSET -> {
            b.birds(6, 0.28f, 0.42f, 3L, Color(0xFF2A0F30).copy(alpha = 0.8f), 0.02f)
            b.clouds(3, 0.30f, 0.55f, 8L, Color(0xFFFFB0A0), 0.10f, 0.005f)
            b.pulse(Offset(w * 0.5f, h * 0.835f), w * 0.38f, Color(0xFFFFE2A0), 0.30f, 8f)
        }
        ThemePreset.DUSK -> {
            b.stars(90, 0.46f, 77L)
            b.clouds(3, 0.20f, 0.50f, 4L, Color(0xFFE59BD0), 0.09f, 0.004f)
            b.pulse(Offset(w * 0.5f, h * 0.93f), w * 0.6f, Color(0xFFF2A27A), 0.20f, 10f)
        }
        ThemePreset.BLUE_HOUR -> {
            b.stars(60, 0.40f, 5L, Color(0xFFDCE8FF))
            b.shimmer(0.84f, 0.925f, 46, 12L, Color(0xFFFFD49A), 0.22f, 0.82f)
            b.birds(3, 0.55f, 0.65f, 14L, Color(0xFFDCE6FF).copy(alpha = 0.75f), 0.012f)
            b.pulse(Offset(w * 0.52f, h * 0.805f), w * 0.30f, Color(0xFFF2A65A), 0.30f, 7f)
            b.custom { t ->
                // surf: foam lines sliding in and out
                for (i in 0 until 4) {
                    val y = h * (0.847f + i * 0.013f)
                    val dx = sin(t * 0.6f + i * 1.3f) * w * 0.03f
                    drawLine(Color(0xFFA8C6EC).copy(alpha = 0.20f - i * 0.03f), Offset(w * 0.06f + dx, y), Offset(w * 0.94f + dx, y), 1.4f * dp, StrokeCap.Round)
                }
            }
        }
        ThemePreset.DAYLIGHT -> {
            b.clouds(5, 0.06f, 0.40f, 12L, Color.White, 0.80f, 0.006f, 0.12f)
            b.ripples(w * 0.30f, h * 0.84f, w * 0.20f, h * 0.03f, 3L, Color.White, 3)
            b.ripples(w * 0.72f, h * 0.90f, w * 0.20f, h * 0.04f, 4L, Color.White, 3)
            b.falling(12, 6L, Color.White, 4f, 0.02f, 1.2f, true, 0.05f, 0.9f)
            b.shimmer(0.75f, 0.98f, 30, 9L, Color.White)
        }
        ThemePreset.NIGHT -> {
            b.stars(70, 0.55f, 99L, Color(0xFFDCE6FF))
            b.clouds(2, 0.20f, 0.40f, 3L, Color(0xFF2A3A6E), 0.22f, 0.003f, 0.14f)
            b.pulse(Offset(w * 0.78f, h * 0.14f), w * 0.26f, Color(0xFFDDE6FF), 0.25f, 9f)
            b.shimmer(0.85f, 0.97f, 34, 15L, Color(0xFFFFC878), 0.0f, 1.0f)
            b.blink(listOf(Offset(w * 0.27f, h * 0.622f), Offset(w * 0.73f, h * 0.622f)), Color(0xFFFF5A5A), 2.2f, 2.4f, 5L)
            b.custom { t ->
                // headlights crossing the bridge
                val deckY = h * 0.822f
                for (i in 0 until 5) {
                    val dir = if (i % 2 == 0) 1f else -1f
                    val u = ((t * 0.035f * (0.8f + 0.1f * i) + i * 0.21f) % 1f)
                    val x = (if (dir > 0f) u else 1f - u) * w
                    val c = if (dir > 0f) Color(0xFFFFF0C8) else Color(0xFFFF8A7A)
                    drawCircle(c.copy(alpha = 0.85f), 1.5f * dp, Offset(x, deckY - 2.5f * dp + (if (dir > 0f) 0f else 2f * dp)))
                }
            }
        }
        ThemePreset.OASIS -> {
            val sun = DayThemes.oasisSun(w, h)
            val (cot, cotW) = DayThemes.oasisCottage(w, h, dp)
            b.stars(46, 0.45f, 14L, Color(0xFFDCE4FF))
            // smoke from the chimney stump of the ruined cottage
            b.smoke(Offset(cot.x + cotW * 0.31f, cot.y - cotW * 0.75f), Color(0xFFCDB8C8))
            b.pulse(sun, w * 0.40f, Color(0xFFF0A05A), 0.22f, 8f)
            b.shimmer(0.914f, 0.936f, 18, 17L, Color.White, 0.25f, 0.75f)
            b.drift(30, 0.70f, 0.97f, 19L, Color(0xFFFFC890), 0.022f)
            b.birds(2, 0.30f, 0.48f, 6L, Color(0xFF2A1A30).copy(alpha = 0.7f), 0.012f)
            // A gust of wind every twelve seconds or so: a few streaks across the sky, grains of sand blown along
            // the dunes, and a little dust off the cottage. About fifty tiny shapes, and only while a gust blows.
            b.custom { t ->
                val u = ((t % 12f) / 6f).coerceIn(0f, 1f)          // 0..1 during the gust, then calm for six seconds
                val g = sin(u * PI.toFloat()).let { it * it }
                if (g > 0.02f) {
                    for (i in 0 until 12) {
                        val p = (u * 1.25f + i * 0.071f) % 1f
                        val x = w * (-0.25f + 1.5f * p)
                        val y = h * (0.12f + 0.50f * (i / 12f)) + sin(t * 0.9f + i) * 5f * dp
                        val len = (60f + (i % 4) * 28f) * dp
                        drawLine(Color.White.copy(alpha = 0.20f * g), Offset(x, y), Offset(x + len, y - 5f * dp), 1.6f * dp, StrokeCap.Round)
                    }
                    for (i in 0 until 30) {
                        val p = (u * 1.7f + i * 0.037f) % 1f
                        val x = w * (-0.1f + 1.2f * p)
                        val y = h * (0.70f + 0.26f * ((i * 0.37f) % 1f)) - sin(p * 9f + i) * 5f * dp
                        drawCircle(Color(0xFFFFC890).copy(alpha = 0.55f * g), 1.3f * dp, Offset(x, y))
                    }
                    for (i in 0 until 4) {
                        val p = (u * 1.1f + i * 0.09f).coerceIn(0f, 1f)
                        drawCircle(
                            Color(0xFFCDB8C8).copy(alpha = 0.16f * g * (1f - p)),
                            (5f + 9f * p) * dp,
                            Offset(cot.x + cotW * (0.1f + 0.9f * p), cot.y - cotW * 0.12f - 8f * dp * p)
                        )
                    }
                }
            }
        }
        ThemePreset.SPRING -> {
            b.clouds(4, 0.08f, 0.35f, 2L, Color.White, 0.80f, 0.005f, 0.11f)
            b.falling(46, 1L, Color(0xFFF8B6CC), 5f, 0.03f, 1.4f, true, 0.0f, 0.97f)
            b.ripples(w * 0.50f, h * 0.855f, w * 0.30f, h * 0.025f, 8L, Color(0xFFFFFFFF), 4)
        }
        ThemePreset.SANDS -> {
            b.stars(30, 0.24f, 61L, Color(0xFFFFE8F0))
            // birds crossing the rose-coloured sky, and a breeze lifting sand along the dunes
            b.birds(4, 0.34f, 0.52f, 77L, Color(0xFF2A1226), 0.012f)
            b.drift(40, 0.74f, 0.93f, 23L, Color(0xFFFFC890), 0.045f)
            // the sun breathes slowly
            b.pulse(DayThemes.sandsSun(w, h), w * 0.55f, Color(0xFFFFB066), 0.22f, 10f)
        }
        ThemePreset.TOWERING_SANDS -> {
            b.stars(36, 0.30f, 83L, Color(0xFFE6F2FF))
            // sand streaming off the crest, a few birds climbing the warm air by the sun, and a slow-breathing sun
            b.drift(26, 0.03f, 0.25f, 31L, Color(0xFFFFE0A0), 0.07f)
            b.birds(3, 0.40f, 0.52f, 5L, Color(0xFF14202C), 0.010f)
            b.pulse(DayThemes.towerSun(w, h), w * 0.55f, Color(0xFFFFB066), 0.24f, 9f)
        }
        ThemePreset.WINTER -> {
            b.stars(50, 0.34f, 63L, Color(0xFFE8F0FF))
            b.falling(70, 1L, Color.White, 1.8f, 0.035f, 0.9f, false)
            b.falling(34, 2L, Color.White, 3.2f, 0.060f, 1.4f, false)
            // doorway light of the big igloo, flickering like a lamp
            b.custom { t ->
                val c = Offset(w * 0.255f, h * 0.9615f)
                val k = 0.75f + 0.25f * sin(t * 5.3f) * sin(t * 2.1f + 1f)
                drawCircle(Brush.radialGradient(listOf(Color(0xFFFFC46B).copy(alpha = 0.34f * k), Color.Transparent), c, w * 0.10f), w * 0.10f, c)
            }
        }
        ThemePreset.AURORA -> {
            b.stars(130, 0.70f, 4242L, Color(0xFFE8FFF6))
            b.custom { t -> with(DayThemes) { drawAurora(w, h, dp, t) } }
            b.meteors(31L, 12f)
            b.smoke(Offset(w * 0.70f + w * 0.060f * 0.23f, h * 0.872f), Color(0xFFB8D8E0), 5, 40f)
        }
        ThemePreset.FIREFLIES -> {
            b.stars(80, 0.55f, 5151L, Color(0xFFEAF6FF))
            // fireflies wandering between the grass blades, each one pulsing on its own rhythm
            b.fireflies(30, 0.72f, 0.97f, 808L, Color(0xFFE6F76B))
            b.shimmer(0.865f, 0.97f, 10, 41L, Color(0xFFB9E4D6), 0.45f, 0.98f)
            b.ripples(w * 0.74f, h * 0.91f, w * 0.20f, h * 0.025f, 12L, Color(0xFFB9E4D6), 3)
        }
        ThemePreset.FARMHOUSE -> {
            b.clouds(4, 0.12f, 0.58f, 303L, Color(0xFFFFEBD2), 0.50f, 0.006f)
            b.birds(4, 0.30f, 0.62f, 91L, Color(0xFF3B4A55), 0.010f)
            b.drift(26, 0.62f, 0.95f, 17L, Color(0xFFFFE7B0), 0.004f)   // dust motes in the morning light
            // the farmer sweeps his porch and the rocking chair tips gently
            b.custom { t ->
                with(DayThemes) {
                    drawFarmerBroom(w, h, kotlin.math.sin(t * 1.7f))
                    drawRockingChair(w, h, 4f * kotlin.math.sin(t * 0.9f))
                }
            }
        }
        ThemePreset.USHIRO -> {
            // low sunlight with dust turning in it, and one ginkgo leaf blown slowly across the far ground
            b.drift(36, 0.05f, 0.95f, 29L, Color(0xFFFFE2B0), 0.007f)
            b.pulse(Offset(w * 1.02f, h * 0.55f), w * 0.9f, Color(0xFFFFC07A), 0.12f, 12f)
            b.custom { t ->
                with(DayThemes) { drawDriftLeaf(w, h, t) }
            }
        }
        // The calm "Gradient" themes: slowly drifting pools of colour, no scenery.
        ThemePreset.LIQUID_JADE, ThemePreset.MIDNIGHT_INK, ThemePreset.LAVENDER_HAZE, ThemePreset.TIDEPOOL,
        ThemePreset.ROSE_SMOKE, ThemePreset.HONEY_DUSK, ThemePreset.SLATE_MIST, ThemePreset.OPAL_DRIFT,
        ThemePreset.PEARL_MILK -> GradientThemes.addMotion(preset, b)
        ThemePreset.CUSTOM_IMAGE -> return null
    }
    return b.build()
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun ThemeSceneryMotionPreview() {
    ThemeSceneryMotion(
        preset = com.mucephei.app.data.model.ThemePreset.USHIRO
    )
}

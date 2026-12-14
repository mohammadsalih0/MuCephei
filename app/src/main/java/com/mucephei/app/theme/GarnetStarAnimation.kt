package com.mucephei.app.theme

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

private const val LOOP_MS = 24_000

private class BgStar(
    val x: Float, val y: Float, val size: Float, val alpha: Float,
    val twinkle: Int, val phase: Float, val depth: Float, val tint: Color, val flare: Boolean
)

private class Dust(val orbit: Float, val squash: Float, val speed: Int, val phase: Float, val size: Float, val alpha: Float)

private const val TAU = (2.0 * PI).toFloat()

/**
 * Mu Cephei, Herschel's "Garnet Star", as a living painting: a drifting nebula, a twinkling field
 * of stars, and the star itself pulsing like the semi-regular variable it is, with diffraction
 * spikes, a ring of orbiting dust and the odd shooting star. Everything is a whole number of
 * cycles per [LOOP_MS], so the loop is seamless, and the whole scene is one Canvas that only redraws.
 */
@Composable
fun MuCepheiStarAnimation(modifier: Modifier = Modifier, animate: Boolean = true) {
    // While the full-screen explorer covers this card, [animate] is false: the card holds one still frame and
    // no animation is running behind the dialog.
    val transition = rememberInfiniteTransition(label = "mu_cephei")
    val time: State<Float> = if (animate) {
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(LOOP_MS, easing = LinearEasing), RepeatMode.Restart),
            label = "mu_cephei_t"
        )
    } else {
        remember { mutableFloatStateOf(0.35f) }
    }

    val stars = remember {
        val r = Random(2143)
        val tints = listOf(Color(0xFFFFFFFF), Color(0xFFCFE0FF), Color(0xFFFFE9CF), Color(0xFFFFD0C0))
        List(84) {
            BgStar(
                x = r.nextFloat(), y = r.nextFloat(),
                size = 0.5f + r.nextFloat() * r.nextFloat() * 2.0f,
                alpha = 0.35f + r.nextFloat() * 0.6f,
                twinkle = 2 + r.nextInt(5),
                phase = r.nextFloat(),
                depth = 0.2f + r.nextFloat(),
                tint = tints[r.nextInt(tints.size)],
                flare = r.nextInt(14) == 0
            )
        }
    }
    val dust = remember {
        val r = Random(7)
        List(26) {
            Dust(
                orbit = 0.10f + r.nextFloat() * 0.13f,
                squash = 0.55f + r.nextFloat() * 0.35f,
                speed = if (r.nextBoolean()) 1 else 2,
                phase = r.nextFloat(),
                size = 0.6f + r.nextFloat() * 1.3f,
                alpha = 0.25f + r.nextFloat() * 0.5f
            )
        }
    }

    Canvas(modifier = modifier) {
        val t = time.value
        val w = size.width
        val h = size.height
        val m = min(w, h)
        val dpx = density
        val centre = Offset(w * 0.5f, h * 0.47f)

        // --- Sky -----------------------------------------------------------------------------
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFF2B0B14), Color(0xFF0C0C20), Color(0xFF04050D)),
                center = centre,
                radius = max(w, h) * 0.85f
            )
        )

        // --- Drifting nebula -------------------------------------------------------------------
        fun blob(cx: Float, cy: Float, dx: Float, dy: Float, k: Int, ph: Float, rad: Float, c: Color, a: Float) {
            val ang = TAU * (k * t + ph)
            val centreB = Offset(w * cx + cos(ang) * w * dx, h * cy + sin(ang) * h * dy)
            drawCircle(
                brush = Brush.radialGradient(listOf(c.copy(alpha = a), Color.Transparent), centreB, rad),
                radius = rad,
                center = centreB
            )
        }
        blob(0.30f, 0.30f, 0.04f, 0.05f, 1, 0.00f, max(w, h) * 0.55f, Color(0xFF8E1B3A), 0.30f)
        blob(0.72f, 0.64f, 0.05f, 0.04f, 1, 0.35f, max(w, h) * 0.50f, Color(0xFF3A2A7A), 0.30f)
        blob(0.55f, 0.20f, 0.03f, 0.05f, 2, 0.60f, max(w, h) * 0.40f, Color(0xFFB4412E), 0.18f)

        // --- Star field --------------------------------------------------------------------------
        for (s in stars) {
            val tw = 0.55f + 0.45f * sin(TAU * (s.twinkle * t + s.phase))
            val px = (s.x * w + sin(TAU * t) * s.depth * 3f * dpx).mod(w)
            val py = s.y * h
            val a = (s.alpha * tw).coerceIn(0f, 1f)
            val rad = s.size * dpx
            drawCircle(s.tint.copy(alpha = a), radius = rad, center = Offset(px, py))
            if (s.flare) {
                val len = rad * (4.5f + 2f * tw)
                val c = s.tint.copy(alpha = a * 0.55f)
                drawLine(c, Offset(px - len, py), Offset(px + len, py), strokeWidth = 0.7f * dpx, cap = StrokeCap.Round)
                drawLine(c, Offset(px, py - len), Offset(px, py + len), strokeWidth = 0.7f * dpx, cap = StrokeCap.Round)
            }
        }

        // --- Shooting stars ----------------------------------------------------------------------
        fun shoot(from: Float, to: Float, ax: Float, ay: Float, bx: Float, by: Float) {
            if (t < from || t > to) return
            val u = (t - from) / (to - from)
            val fade = sin(PI.toFloat() * u)
            val head = Offset(w * (ax + (bx - ax) * u), h * (ay + (by - ay) * u))
            val tailU = (u - 0.28f).coerceAtLeast(0f)
            val tail = Offset(w * (ax + (bx - ax) * tailU), h * (ay + (by - ay) * tailU))
            drawLine(
                brush = Brush.linearGradient(
                    listOf(Color.Transparent, Color.White.copy(alpha = 0.9f * fade)),
                    start = tail, end = head
                ),
                start = tail, end = head, strokeWidth = 1.6f * dpx, cap = StrokeCap.Round
            )
            drawCircle(Color.White.copy(alpha = fade), radius = 1.5f * dpx, center = head)
        }
        shoot(0.30f, 0.345f, 0.10f, 0.08f, 0.42f, 0.30f)
        shoot(0.78f, 0.82f, 0.94f, 0.14f, 0.64f, 0.36f)

        // --- The Garnet Star -----------------------------------------------------------------------
        // Slow, slightly irregular breathing: two whole-number harmonics of the loop.
        val pulse = (0.5f + 0.34f * sin(TAU * 6 * t) + 0.16f * sin(TAU * 4 * t + 1f)).coerceIn(0f, 1f)

        // Wide crimson halo
        val halo = m * (0.50f + 0.05f * pulse)
        drawCircle(
            brush = Brush.radialGradient(
                listOf(Color(0xFFD1243F).copy(alpha = 0.34f + 0.12f * pulse), Color(0xFF7A1030).copy(alpha = 0.14f), Color.Transparent),
                centre, halo
            ),
            radius = halo, center = centre
        )

        // Orbiting dust, behind the core
        for (d in dust) {
            val ang = TAU * (d.speed * t + d.phase)
            val rx = m * d.orbit * (1f + 0.04f * pulse)
            val p = Offset(centre.x + cos(ang) * rx, centre.y + sin(ang) * rx * d.squash)
            drawCircle(Color(0xFFFFB27A).copy(alpha = d.alpha * (0.6f + 0.4f * pulse)), d.size * dpx, p)
        }

        // Thin pulsing ring
        drawCircle(
            color = Color(0xFFFF8F6B).copy(alpha = 0.10f + 0.10f * pulse),
            radius = m * (0.17f + 0.015f * pulse),
            center = centre,
            style = Stroke(width = 1f * dpx)
        )

        // Diffraction spikes, with a gentle sway
        val sway = sin(TAU * t) * 5f
        fun spike(angleDeg: Float, length: Float, alpha: Float, width: Float) {
            val rad = Math.toRadians((angleDeg + sway).toDouble())
            val dx = cos(rad).toFloat() * length
            val dy = sin(rad).toFloat() * length
            val a = Offset(centre.x - dx, centre.y - dy)
            val b = Offset(centre.x + dx, centre.y + dy)
            drawLine(
                brush = Brush.linearGradient(
                    listOf(Color.Transparent, Color(0xFFFFC9A8).copy(alpha = alpha), Color.Transparent),
                    start = a, end = b
                ),
                start = a, end = b, strokeWidth = width * dpx, cap = StrokeCap.Round
            )
        }
        val longSpike = m * (0.44f + 0.05f * pulse)
        spike(0f, longSpike, 0.75f, 1.6f)
        spike(90f, longSpike, 0.75f, 1.6f)
        spike(45f, longSpike * 0.52f, 0.40f, 1.1f)
        spike(135f, longSpike * 0.52f, 0.40f, 1.1f)

        // Mid glow and hot core
        val mid = m * (0.23f + 0.035f * pulse)
        drawCircle(
            brush = Brush.radialGradient(
                listOf(Color(0xFFFF6A3D).copy(alpha = 0.62f), Color(0xFFC1163A).copy(alpha = 0.28f), Color.Transparent),
                centre, mid
            ),
            radius = mid, center = centre
        )
        val core = m * (0.085f + 0.014f * pulse)
        drawCircle(
            brush = Brush.radialGradient(
                listOf(Color(0xFFFFF1DD), Color(0xFFFFA25E), Color(0xFFE23B4B).copy(alpha = 0.85f), Color.Transparent),
                centre, core
            ),
            radius = core, center = centre
        )

        // --- Vignette --------------------------------------------------------------------------------
        drawRect(
            brush = Brush.radialGradient(
                listOf(Color.Transparent, Color.Black.copy(alpha = 0.5f)),
                center = centre, radius = max(w, h) * 0.78f
            )
        )
    }
}

private fun Float.mod(n: Float): Float = ((this % n) + n) % n

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun MuCepheiStarAnimationPreview() {
    MuCepheiStarAnimation()
}

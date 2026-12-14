package com.mucephei.app.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import com.mucephei.app.data.model.ThemePreset
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Everything about one time-of-day theme: its colours, sky ramp, ambient glows and the layered
 * silhouette scene drawn on top. Looked up by [DayThemes.of]; the existing theme files fall through
 * to it for the presets they do not know.
 */
internal class DayTheme(
    val title: String,
    val subtitle: String,
    val accent: Color,
    val scheme: ColorScheme,
    /** Sky ramp, top to bottom, as (position, colour). */
    val sky: List<Pair<Float, Color>>,
    /** Soft pools of light drawn over the sky. */
    val glows: (w: Float, h: Float) -> List<Brush>,
    /** Builds the cached still scenery. `animated` is true when SceneryMotion draws the moving parts. */
    val scene: CacheDrawScope.(animated: Boolean) -> (DrawScope.() -> Unit)
) {
    val swatch: List<Color> get() = listOf(sky.first().second, sky[sky.size / 2].second, sky[sky.size - 2].second)
}

internal object DayThemes {

    val presets = listOf(
        ThemePreset.SUNRISE, ThemePreset.SUNSET, ThemePreset.DUSK, ThemePreset.BLUE_HOUR,
        ThemePreset.DAYLIGHT, ThemePreset.NIGHT, ThemePreset.OASIS, ThemePreset.SPRING, ThemePreset.SANDS,
        ThemePreset.TOWERING_SANDS, ThemePreset.WINTER, ThemePreset.AURORA, ThemePreset.FIREFLIES, ThemePreset.FARMHOUSE,
        ThemePreset.USHIRO
    )

    fun of(preset: ThemePreset): DayTheme? = all[preset]

    // ── Small drawing helpers ─────────────────────────────────────────────────────────────

    private fun halo(center: Offset, radius: Float, color: Color, alpha: Float): Brush =
        Brush.radialGradient(listOf(color.copy(alpha = alpha), Color.Transparent), center, radius)

    private class Stars(val x: FloatArray, val y: FloatArray, val r: FloatArray, val a: FloatArray)

    private fun makeStars(w: Float, h: Float, dp: Float, seed: Long, count: Int, maxY: Float): Stars {
        val rnd = Random(seed)
        val s = Stars(FloatArray(count), FloatArray(count), FloatArray(count), FloatArray(count))
        for (i in 0 until count) {
            s.x[i] = rnd.nextFloat() * w
            s.y[i] = rnd.nextFloat().pow(1.3f) * h * maxY
            s.r[i] = (0.5f + rnd.nextFloat() * 1.0f) * dp
            s.a[i] = 0.30f + rnd.nextFloat() * 0.65f
        }
        return s
    }

    private fun DrawScope.drawStars(s: Stars, tint: Color = Color.White) {
        for (i in s.x.indices) drawCircle(tint.copy(alpha = s.a[i]), s.r[i], Offset(s.x[i], s.y[i]))
    }

    private fun DrawScope.sparkle(p: Offset, arm: Float, stroke: Float, alpha: Float) {
        val c = Color.White.copy(alpha = alpha)
        drawLine(c, Offset(p.x - arm, p.y), Offset(p.x + arm, p.y), stroke, StrokeCap.Round)
        drawLine(c, Offset(p.x, p.y - arm), Offset(p.x, p.y + arm), stroke, StrokeCap.Round)
        drawCircle(Color.White.copy(alpha = alpha), stroke * 1.6f, p)
    }

    /** A row of two-tier firs along [baseY]. */
    private fun pineRow(w: Float, h: Float, baseY: Float, treeH: Float, seed: Long): Path {
        val rnd = Random(seed)
        val p = Path()
        p.moveTo(0f, h)
        p.lineTo(0f, baseY)
        var x = -treeH * 0.2f
        while (x < w + treeH) {
            val th = treeH * (0.55f + rnd.nextFloat() * 0.75f)
            val tw = th * 0.50f
            p.lineTo(x - tw * 0.5f, baseY)
            p.lineTo(x - tw * 0.16f, baseY - th * 0.45f)
            p.lineTo(x - tw * 0.30f, baseY - th * 0.45f)
            p.lineTo(x, baseY - th)
            p.lineTo(x + tw * 0.30f, baseY - th * 0.45f)
            p.lineTo(x + tw * 0.16f, baseY - th * 0.45f)
            p.lineTo(x + tw * 0.5f, baseY)
            x += tw * (0.55f + rnd.nextFloat() * 0.5f)
        }
        p.lineTo(w, baseY)
        p.lineTo(w, h)
        p.close()
        return p
    }

    private class Skyline(val path: Path, val windows: List<Offset>)

    /** A block skyline; [litChance] of the windows glow. */
    private fun skyline(
        w: Float, h: Float, baseY: Float, minH: Float, maxH: Float,
        minW: Float, maxW: Float, seed: Long, dp: Float, litChance: Float
    ): Skyline {
        val rnd = Random(seed)
        val p = Path()
        val lit = ArrayList<Offset>()
        p.moveTo(0f, h)
        p.lineTo(0f, baseY)
        var x = 0f
        while (x < w) {
            val bw = minW + rnd.nextFloat() * (maxW - minW)
            val bh = minH + rnd.nextFloat() * (maxH - minH)
            val top = baseY - bh
            p.lineTo(x, top)
            p.lineTo(x + bw, top)
            p.lineTo(x + bw, baseY)
            if (litChance > 0f) {
                var wy = top + 6f * dp
                while (wy < baseY - 6f * dp) {
                    var wx = x + 4f * dp
                    while (wx < x + bw - 5f * dp) {
                        if (rnd.nextFloat() < litChance) lit.add(Offset(wx, wy))
                        wx += 7f * dp
                    }
                    wy += 9f * dp
                }
            }
            x += bw
        }
        p.lineTo(w, h)
        p.close()
        return Skyline(p, lit)
    }

    private class CloudPuff(val brush: Brush, val center: Offset, val radius: Float)

    private fun clouds(w: Float, h: Float, seed: Long, count: Int, y0: Float, y1: Float, color: Color, alpha: Float): List<CloudPuff> {
        val rnd = Random(seed)
        val out = ArrayList<CloudPuff>()
        repeat(count) {
            val cx = rnd.nextFloat() * w
            val cy = h * (y0 + rnd.nextFloat() * (y1 - y0))
            val base = w * (0.08f + rnd.nextFloat() * 0.07f)
            for (k in 0 until 4) {
                val c = Offset(cx + (k - 1.5f) * base * 0.8f, cy + (if (k % 2 == 0) 0f else -base * 0.22f))
                val r = base * (0.8f + 0.25f * (k % 3))
                out.add(CloudPuff(halo(c, r, color, alpha), c, r))
            }
        }
        return out
    }

    private fun DrawScope.drawPalm(base: Offset, height: Float, lean: Float, color: Color, dp: Float) {
        val top = Offset(base.x + lean, base.y - height)
        val trunk = Path().apply {
            moveTo(base.x, base.y)
            quadraticBezierTo(base.x + lean * 0.15f, base.y - height * 0.6f, top.x, top.y)
        }
        drawPath(trunk, color, style = Stroke(width = 4.5f * dp, cap = StrokeCap.Round))
        val len = height * 0.55f
        for (i in 0 until 8) {
            val a = (-165f + i * (150f / 7f)) * PI.toFloat() / 180f
            val end = Offset(top.x + cos(a) * len, top.y + sin(a) * len * 0.55f + len * 0.42f)
            val ctrl = Offset(top.x + cos(a) * len * 0.55f, top.y + sin(a) * len * 0.75f - len * 0.12f)
            val frond = Path().apply {
                moveTo(top.x, top.y)
                quadraticBezierTo(ctrl.x, ctrl.y, end.x, end.y)
            }
            drawPath(frond, color, style = Stroke(width = 3f * dp, cap = StrokeCap.Round))
        }
        drawCircle(color, 4f * dp, top)
    }

    private fun DrawScope.drawBird(c: Offset, size: Float, color: Color, dp: Float) {
        val st = Stroke(width = 1.6f * dp, cap = StrokeCap.Round)
        val l = Path().apply {
            moveTo(c.x - size, c.y - size * 0.25f)
            quadraticBezierTo(c.x - size * 0.5f, c.y - size * 0.55f, c.x, c.y)
        }
        val r = Path().apply {
            moveTo(c.x, c.y)
            quadraticBezierTo(c.x + size * 0.5f, c.y - size * 0.55f, c.x + size, c.y - size * 0.25f)
        }
        drawPath(l, color, style = st)
        drawPath(r, color, style = st)
    }

    private fun DrawScope.mistBand(w: Float, y0: Float, y1: Float, color: Color, alpha: Float) {
        drawRect(
            brush = Brush.verticalGradient(
                listOf(Color.Transparent, color.copy(alpha = alpha), Color.Transparent), startY = y0, endY = y1
            ),
            topLeft = Offset(0f, y0), size = Size(w, y1 - y0)
        )
    }

    // ── More drawing helpers (scenery) ────────────────────────────────────────────────────

    private fun quad(a: Offset, c: Offset, b: Offset, t: Float): Offset {
        val u = 1f - t
        return Offset(u * u * a.x + 2f * u * t * c.x + t * t * b.x, u * u * a.y + 2f * u * t * c.y + t * t * b.y)
    }

    /** Height of a smooth [ridgePath] at [x], so things can be set exactly on a crest. */
    internal fun ridgeYAt(w: Float, h: Float, baseY: Float, amp: Float, cycles: Float, phase: Float, x: Float): Float {
        val a = phase + cycles * 2f * PI.toFloat() * (x / w)
        return baseY - amp * (0.55f * sin(a) + 0.28f * sin(2.3f * a + 1f) + 0.6f)
    }

    private fun DrawScope.discCloud(c: Offset, s: Float, color: Color) {
        drawOval(color, Offset(c.x - s * 1.2f, c.y - s * 0.18f), Size(s * 2.4f, s * 0.36f))
        drawCircle(color, s * 0.38f, Offset(c.x - s * 0.45f, c.y - s * 0.22f))
        drawCircle(color, s * 0.52f, Offset(c.x + s * 0.05f, c.y - s * 0.34f))
        drawCircle(color, s * 0.34f, Offset(c.x + s * 0.62f, c.y - s * 0.20f))
    }

    /** A round-canopy tree with a lit upper left. */
    private fun DrawScope.roundTree(base: Offset, height: Float) {
        val tw = height * 0.07f
        drawRect(Color(0xFF5B3A29), Offset(base.x - tw / 2f, base.y - height * 0.42f), Size(tw, height * 0.42f))
        val r = height * 0.30f
        val cy = base.y - height * 0.62f
        drawCircle(Color(0xFF2B7F49), r, Offset(base.x, cy))
        drawCircle(Color(0xFF2B7F49), r * 0.78f, Offset(base.x - r * 0.75f, cy + r * 0.28f))
        drawCircle(Color(0xFF2B7F49), r * 0.78f, Offset(base.x + r * 0.75f, cy + r * 0.28f))
        drawCircle(Color(0xFF3FA25F), r * 0.72f, Offset(base.x - r * 0.18f, cy - r * 0.18f))
        drawCircle(Color(0xFF5CBF7A), r * 0.42f, Offset(base.x - r * 0.35f, cy - r * 0.38f))
    }

    /** A cloud of cherry blossom: many overlapping pink discs inside an ellipse. */
    private fun DrawScope.blossoms(center: Offset, rx: Float, ry: Float, count: Int, seed: Long, dp: Float) {
        val rnd = Random(seed)
        val cols = listOf(Color(0xFFF8BBD0), Color(0xFFF4A6C0), Color(0xFFFCE4EC), Color(0xFFFFFFFF), Color(0xFFF6B3CB))
        repeat(count) {
            val a = rnd.nextFloat() * 6.2832f
            val d = sqrt(rnd.nextFloat())
            val p = Offset(center.x + cos(a) * rx * d, center.y + sin(a) * ry * d)
            drawCircle(cols[rnd.nextInt(cols.size)].copy(alpha = 0.78f + rnd.nextFloat() * 0.2f), (5f + rnd.nextFloat() * 9f) * dp, p)
        }
    }

    private fun DrawScope.lilyPad(c: Offset, rx: Float, fill: Color, water: Color) {
        val ry = rx * 0.34f
        drawOval(fill, Offset(c.x - rx, c.y - ry), Size(rx * 2f, ry * 2f))
        drawLine(water, c, Offset(c.x + rx * 0.95f, c.y - ry * 0.3f), rx * 0.12f)
        drawOval(Color.White.copy(alpha = 0.28f), Offset(c.x - rx * 0.6f, c.y - ry * 0.75f), Size(rx * 0.9f, ry * 0.7f))
    }

    /** A lotus seen from the side: fanned petals, white at the base blushing to rose at the tips. */
    private fun DrawScope.lotus(cx: Float, cy: Float, s: Float, dp: Float) {
        fun petal(angle: Float, len: Float, wid: Float, front: Boolean) {
            val p = Path().apply {
                moveTo(cx, cy)
                cubicTo(cx - wid, cy - len * 0.30f, cx - wid * 0.8f, cy - len * 0.85f, cx, cy - len)
                cubicTo(cx + wid * 0.8f, cy - len * 0.85f, cx + wid, cy - len * 0.30f, cx, cy)
                close()
            }
            rotate(angle, Offset(cx, cy)) {
                drawPath(
                    p,
                    Brush.linearGradient(
                        listOf(Color(0xFFFFFFFF), Color(0xFFFBD3E2), Color(0xFFEE97BB)),
                        Offset(cx, cy), Offset(cx, cy - len)
                    )
                )
                drawPath(p, Color(0xFFD9578D).copy(alpha = if (front) 0.38f else 0.22f), style = Stroke(1.2f * dp))
            }
        }
        for (a in listOf(-78f, -52f, 52f, 78f)) petal(a, s * 0.80f, s * 0.30f, false)
        for (a in listOf(-26f, 26f)) petal(a, s * 0.92f, s * 0.32f, false)
        petal(0f, s, s * 0.33f, true)
        for (a in listOf(-14f, 14f)) petal(a, s * 0.82f, s * 0.28f, true)
        drawOval(Color(0xFFFFD66B).copy(alpha = 0.9f), Offset(cx - s * 0.10f, cy - s * 0.10f), Size(s * 0.20f, s * 0.10f))
    }

    private fun DrawScope.snowPine(x: Float, baseY: Float, th: Float) {
        for (i in 0 until 3) {
            val top = baseY - th * (0.45f + i * 0.27f)
            val bot = baseY - th * (i * 0.27f)
            val half = th * (0.26f - i * 0.06f)
            val body = Path().apply { moveTo(x - half, bot); lineTo(x, top); lineTo(x + half, bot); close() }
            drawPath(body, Color(0xFF17394A))
            val k = bot - top
            val cap = Path().apply {
                moveTo(x - half * 0.55f, bot - k * 0.45f); lineTo(x, top); lineTo(x + half * 0.55f, bot - k * 0.45f)
                lineTo(x + half * 0.2f, bot - k * 0.32f); lineTo(x - half * 0.2f, bot - k * 0.40f); close()
            }
            drawPath(cap, Color(0xFFE9F2FB))
        }
        drawRect(Color(0xFF3A2A22), Offset(x - th * 0.02f, baseY), Size(th * 0.04f, th * 0.06f))
    }

    /** An igloo of ice blocks with a tunnel entrance; [lit] puts a warm light in the doorway. */
    private fun DrawScope.igloo(cx: Float, baseY: Float, r: Float, lit: Boolean) {
        val dome = Path().apply {
            moveTo(cx - r, baseY)
            arcTo(Rect(cx - r, baseY - r * 0.95f, cx + r, baseY + r * 0.95f), 180f, 180f, false)
            close()
        }
        drawPath(
            dome,
            Brush.linearGradient(
                listOf(Color(0xFFF2F7FD), Color(0xFFC9D9EE), Color(0xFF9FB6D8)),
                Offset(cx - r, baseY - r), Offset(cx + r, baseY)
            )
        )
        val seam = Color(0xFF7F98BE).copy(alpha = 0.55f)
        val sw = max(0.8f, r * 0.012f)
        val rows = floatArrayOf(0.0f, 0.22f, 0.44f, 0.64f, 0.82f, 0.95f)
        for (k in 1 until rows.size - 1) {
            val f = rows[k]
            val y = baseY - r * 0.95f * f
            val hw = r * sqrt(1f - f * f)
            drawLine(seam, Offset(cx - hw, y), Offset(cx + hw, y), sw)
        }
        for (k in 0 until rows.size - 2) {
            val f0 = rows[k]; val f1 = rows[k + 1]
            val y0 = baseY - r * 0.95f * f0; val y1 = baseY - r * 0.95f * f1
            val hw = r * sqrt(1f - f1 * f1)
            var x = -hw + (if (k % 2 == 0) 0f else r * 0.14f)
            while (x < hw) {
                drawLine(seam, Offset(cx + x, y0), Offset(cx + x, y1), sw)
                x += r * 0.28f
            }
        }
        val tr = r * 0.36f
        val tx = cx + r * 0.05f
        val ty = baseY + r * 0.06f
        val tunnel = Path().apply {
            moveTo(tx - tr, ty)
            arcTo(Rect(tx - tr, ty - tr * 1.1f, tx + tr, ty + tr * 1.1f), 180f, 180f, false)
            close()
        }
        drawPath(
            tunnel,
            Brush.linearGradient(listOf(Color(0xFFE7F0FA), Color(0xFFAFC3E0)), Offset(tx - tr, ty - tr), Offset(tx + tr, ty))
        )
        val dr = tr * 0.58f
        val door = Path().apply {
            moveTo(tx - dr, ty)
            arcTo(Rect(tx - dr, ty - dr * 1.2f, tx + dr, ty + dr * 1.2f), 180f, 180f, false)
            close()
        }
        if (lit) {
            drawOval(Color(0xFFFFB454).copy(alpha = 0.30f), Offset(tx - tr * 1.7f, ty - tr * 0.08f), Size(tr * 3.4f, tr * 0.75f))
            drawPath(door, Brush.verticalGradient(listOf(Color(0xFFFFD98A), Color(0xFFE8892F)), ty - dr * 1.2f, ty))
        } else {
            drawPath(door, Color(0xFF2A3A5C))
        }
    }

    /**
     * The ruined cottage from the introduction: broken walls, a doorway, a sagging roof with a bite out of it and a
     * stump of chimney. It is ruined but still a shelter, with a warm light in the window.
     */
    private fun DrawScope.ruinedCottage(base: Offset, w0: Float) {
        val bw = w0
        val wh = bw * 0.5f
        val x0 = base.x - bw / 2f
        val x1 = base.x + bw / 2f
        val y = base.y
        val wall = Color(0xFF2E1C2A)
        val ink = Color(0xFF160E1C)
        // Walls with a jagged, crumbled top edge
        val walls = Path().apply {
            moveTo(x0, y)
            lineTo(x0, y - wh)
            lineTo(x0 + bw * 0.07f, y - wh * 1.06f)
            lineTo(x0 + bw * 0.16f, y - wh * 0.84f)
            lineTo(x0 + bw * 0.27f, y - wh * 0.96f)
            lineTo(x0 + bw * 0.45f, y - wh * 0.88f)
            lineTo(x0 + bw * 0.62f, y - wh * 0.74f)
            lineTo(x0 + bw * 0.74f, y - wh * 0.86f)
            lineTo(x0 + bw * 0.88f, y - wh * 0.66f)
            lineTo(x1, y - wh * 0.78f)
            lineTo(x1, y)
            close()
        }
        drawPath(walls, wall)
        // Chimney stump
        drawRect(wall, Offset(x0 + bw * 0.76f, y - wh * 1.5f), Size(bw * 0.1f, wh * 0.7f))
        // Rafters showing through the gap in the roof
        val wood = Color(0xFF3A2A2A)
        drawLine(wood, Offset(x0 + bw * 0.30f, y - wh * 1.0f), Offset(x0 + bw * 0.5f, y - wh * 1.75f), 1.6f * density)
        drawLine(wood, Offset(x0 + bw * 0.62f, y - wh * 0.84f), Offset(x0 + bw * 0.55f, y - wh * 1.6f), 1.6f * density)
        // The roof: still there, sagging, with a bite missing near the right
        val roof = Path().apply {
            moveTo(x0 - bw * 0.05f, y - wh * 0.98f)
            lineTo(x0 + bw * 0.40f, y - wh * 1.95f)
            lineTo(x0 + bw * 0.52f, y - wh * 1.84f)
            lineTo(x0 + bw * 0.58f, y - wh * 1.58f)
            lineTo(x0 + bw * 0.66f, y - wh * 1.66f)
            lineTo(x0 + bw * 0.72f, y - wh * 1.36f)
            lineTo(x1 + bw * 0.04f, y - wh * 0.96f)
            lineTo(x1 - bw * 0.04f, y - wh * 0.84f)
            lineTo(x0 + bw * 0.70f, y - wh * 1.18f)
            lineTo(x0 + bw * 0.52f, y - wh * 1.42f)
            lineTo(x0 + bw * 0.40f, y - wh * 1.68f)
            lineTo(x0 + bw * 0.06f, y - wh * 0.84f)
            close()
        }
        drawPath(roof, ink)
        // Window and doorway, warm inside
        val win = Offset(x0 + bw * 0.12f, y - wh * 0.72f)
        val winC = Offset(win.x + bw * 0.05f, win.y + wh * 0.16f)
        drawCircle(Brush.radialGradient(listOf(Color(0xFFFFD27F).copy(alpha = 0.5f), Color.Transparent), winC, bw * 0.45f), bw * 0.45f, winC)
        drawRect(Color(0xFFFFD27F), win, Size(bw * 0.1f, wh * 0.32f))
        val dw = bw * 0.18f
        val dh = wh * 0.7f
        val dx = base.x - bw * 0.02f
        drawRoundRect(Color(0xFF0A060D), Offset(dx - dw / 2f, y - dh), Size(dw, dh), CornerRadius(dw / 2f, dw / 2f))
        drawRect(Color(0xFF0A060D), Offset(dx - dw / 2f, y - dh * 0.5f), Size(dw, dh * 0.5f))
        val glowC = Offset(dx, y - dh * 0.4f)
        drawCircle(Brush.radialGradient(listOf(Color(0xFFFFA45C).copy(alpha = 0.35f), Color.Transparent), glowC, bw * 0.4f), bw * 0.4f, glowC)
    }

    private fun DrawScope.cottage(base: Offset, w0: Float) {
        val bw = w0
        val bh = w0 * 0.55f
        drawRect(Color(0xFF3A2234), Offset(base.x - bw / 2f, base.y - bh), Size(bw, bh))
        val roof = Path().apply {
            moveTo(base.x - bw * 0.6f, base.y - bh); lineTo(base.x, base.y - bh - bh * 0.8f); lineTo(base.x + bw * 0.6f, base.y - bh); close()
        }
        drawPath(roof, Color(0xFF1E1220))
        drawRect(Color(0xFF1E1220), Offset(base.x + bw * 0.22f, base.y - bh - bh * 0.85f), Size(bw * 0.12f, bh * 0.5f))
        val win = Offset(base.x - bw * 0.30f, base.y - bh * 0.75f)
        val winC = Offset(win.x + bw * 0.11f, win.y + bh * 0.18f)
        drawCircle(Brush.radialGradient(listOf(Color(0xFFFFD27F).copy(alpha = 0.55f), Color.Transparent), winC, bw * 0.5f), bw * 0.5f, winC)
        drawRect(Color(0xFFFFD27F), win, Size(bw * 0.22f, bh * 0.36f))
        drawRect(Color(0xFF2A1A20), Offset(base.x + bw * 0.08f, base.y - bh * 0.62f), Size(bw * 0.2f, bh * 0.62f))
    }

    private fun DrawScope.camel(x: Float, y: Float, s: Float, color: Color) {
        drawOval(color, Offset(x - s * 0.5f, y - s * 0.55f), Size(s, s * 0.42f))
        drawCircle(color, s * 0.17f, Offset(x - s * 0.12f, y - s * 0.62f))
        drawLine(color, Offset(x + s * 0.4f, y - s * 0.45f), Offset(x + s * 0.62f, y - s * 0.95f), s * 0.09f, StrokeCap.Round)
        drawCircle(color, s * 0.09f, Offset(x + s * 0.68f, y - s * 0.98f))
        for (lx in listOf(-0.38f, -0.2f, 0.2f, 0.36f)) drawLine(color, Offset(x + lx * s, y - s * 0.18f), Offset(x + lx * s, y), s * 0.06f)
    }

    // ── The themes ────────────────────────────────────────────────────────────────────────
    //
    // Every sky keeps its bright band (the sun, the afterglow) low, near the horizon, and dark/saturated where
    // text sits, so accent and body text stay readable (checked against each ramp: body text 4.5:1, accents 3.5:1
    // down to about two thirds of the screen). The two light themes use dark text instead.
    //
    // `animated` is true when the Animate option is on: things that move (stars, clouds, petals, snow...) are then
    // left out of this cached layer and drawn by SceneryMotion instead.

    private val all: Map<ThemePreset, DayTheme> by lazy {
        mapOf(
            ThemePreset.SUNRISE to sunrise(),
            ThemePreset.SUNSET to sunset(),
            ThemePreset.DUSK to dusk(),
            ThemePreset.BLUE_HOUR to blueHour(),
            ThemePreset.DAYLIGHT to daylight(),
            ThemePreset.NIGHT to night(),
            ThemePreset.OASIS to oasis(),
            ThemePreset.SPRING to spring(),
            ThemePreset.SANDS to sands(),
            ThemePreset.TOWERING_SANDS to toweringSands(),
            ThemePreset.WINTER to winter(),
            ThemePreset.AURORA to aurora(),
            ThemePreset.FIREFLIES to fireflies(),
            ThemePreset.FARMHOUSE to farmhouse(),
            ThemePreset.USHIRO to ushiro()
        ) + GradientThemes.themes   // the calm "Gradient" category lives in its own file
    }

    /** Blue sky, the sun coming up white behind green hills full of flowers, and three trees. */
    private fun sunrise() = DayTheme(
        title = "Sunrise", subtitle = "Blue sky, white sun, green hills",
        accent = Color(0xFFFFE88F),
        scheme = darkColorScheme(
            primary = Color(0xFFFFE88F), onPrimary = Color(0xFF3A3000),
            secondary = Color(0xFFA8EAFF), onSecondary = Color(0xFF00303D),
            tertiary = Color(0xFFFFB3C7),
            background = Color(0xFF1B5FB5), surface = Color(0xFF123F7A), surfaceVariant = Color(0xFF2A6CB8),
            onBackground = Color.White, onSurface = Color.White, outline = Color(0xFF9CC8F0)
        ),
        sky = listOf(
            0.00f to Color(0xFF0B3A80), 0.35f to Color(0xFF184F9E), 0.55f to Color(0xFF1F63B0), 0.66f to Color(0xFF2A6EBC),
            0.74f to Color(0xFF5F9BDD), 0.80f to Color(0xFFCBE3F8), 0.85f to Color(0xFFFFFFFF), 1.00f to Color(0xFF1E6B3C)
        ),
        glows = { w, h -> listOf(halo(Offset(w * 0.5f, h * 0.84f), w * 0.32f, Color.White, 0.40f)) },
        scene = { animated ->
            val w = size.width; val h = size.height; val dp = density
            val rnd = Random(8L)
            val sun = Offset(w * 0.5f, h * 0.835f)
            val sunHalo = halo(sun, w * 0.42f, Color.White, 0.65f)
            val puffs = clouds(w, h, 7L, 5, 0.14f, 0.52f, Color(0xFFFFF6F0), 0.40f)
            val farHills = ridgePath(w, h, h * 0.838f, h * 0.030f, 1.6f, 0.7f, false)
            val hill1 = ridgePath(w, h, h * 0.868f, h * 0.034f, 1.1f, 2.1f, false)
            val hill2 = ridgePath(w, h, h * 0.918f, h * 0.036f, 0.9f, 3.9f, false)
            val hill3 = ridgePath(w, h, h * 0.968f, h * 0.026f, 0.7f, 5.2f, false)
            val flowerCols = listOf(Color(0xFFFFD84D), Color.White, Color(0xFFFF8FB8), Color(0xFFB47CFF), Color(0xFFFF6B5C))
            val n = 240
            val fx = FloatArray(n) { rnd.nextFloat() * w }
            val fy = FloatArray(n) { h * (0.878f + rnd.nextFloat().pow(0.8f) * 0.10f) }
            val fc = IntArray(n) { rnd.nextInt(flowerCols.size) }
            val fr = FloatArray(n) { (1.2f + rnd.nextFloat() * 1.6f) * dp }
            val draw: DrawScope.() -> Unit = {
                for (k in 0 until 17) {
                    val a = (-168f + k * 9.5f) * PI.toFloat() / 180f
                    drawLine(
                        Color.White.copy(alpha = 0.07f),
                        Offset(sun.x + cos(a) * w * 0.07f, sun.y + sin(a) * w * 0.07f),
                        Offset(sun.x + cos(a) * w * 0.95f, sun.y + sin(a) * w * 0.95f),
                        strokeWidth = 6f * dp, cap = StrokeCap.Round
                    )
                }
                drawCircle(sunHalo, w * 0.42f, sun)
                drawCircle(Color.White, w * 0.055f, sun)
                if (!animated) {
                    puffs.forEach { drawCircle(it.brush, it.radius, it.center) }
                    drawBird(Offset(w * 0.22f, h * 0.42f), 7f * dp, Color.White.copy(alpha = 0.85f), dp)
                    drawBird(Offset(w * 0.30f, h * 0.39f), 6f * dp, Color.White.copy(alpha = 0.80f), dp)
                    drawBird(Offset(w * 0.27f, h * 0.45f), 5f * dp, Color.White.copy(alpha = 0.75f), dp)
                }
                drawPath(farHills, Color(0xFF9CD79A))
                mistBand(w, h * 0.82f, h * 0.88f, Color.White, 0.30f)
                drawPath(hill1, Color(0xFF6FC37E))
                // the trio of trees on the middle hill
                roundTree(Offset(w * 0.64f, h * 0.892f), h * 0.088f)
                roundTree(Offset(w * 0.72f, h * 0.886f), h * 0.068f)
                roundTree(Offset(w * 0.785f, h * 0.881f), h * 0.050f)
                drawPath(hill2, Color(0xFF45A862))
                drawPath(hill3, Color(0xFF237F48))
                for (i in 0 until n) drawCircle(flowerCols[fc[i]], fr[i], Offset(fx[i], fy[i]))
            }
            draw
        }
    )

    /** A low red sun behind layered black peaks, with a flock of birds. */
    private fun sunset() = DayTheme(
        title = "Sunset", subtitle = "Crimson sky, black peaks",
        accent = Color(0xFFFFC0A0),
        scheme = darkColorScheme(
            primary = Color(0xFFFFC0A0), onPrimary = Color(0xFF3A1400),
            secondary = Color(0xFFFFA0C8), onSecondary = Color(0xFF3A0A24),
            tertiary = Color(0xFFFFC46B),
            background = Color(0xFF3A1A4A), surface = Color(0xFF2C1038), surfaceVariant = Color(0xFF4A2258),
            onBackground = Color(0xFFFFF1EA), onSurface = Color(0xFFFFF1EA), outline = Color(0xFFB0708A)
        ),
        sky = listOf(
            0.00f to Color(0xFF1F1546), 0.25f to Color(0xFF381A62), 0.46f to Color(0xFF5C2563), 0.66f to Color(0xFF7E2F62),
            0.74f to Color(0xFFC04450), 0.82f to Color(0xFFFF8A3D), 0.90f to Color(0xFFFFC46B), 1.00f to Color(0xFF1D0F26)
        ),
        glows = { w, h -> listOf(halo(Offset(w * 0.5f, h * 0.88f), w * 0.7f, Color(0xFFFF8A3D), 0.40f)) },
        scene = { animated ->
            val w = size.width; val h = size.height; val dp = density
            val sun = Offset(w * 0.5f, h * 0.835f)
            val sunHalo = halo(sun, w * 0.38f, Color(0xFFFFE2A0), 0.55f)
            val farthest = ridgePath(w, h, h * 0.805f, h * 0.040f, 2.0f, 0.3f, true, 37L)
            val far = ridgePath(w, h, h * 0.838f, h * 0.062f, 1.3f, 0.9f, true, 41L)
            val mid = ridgePath(w, h, h * 0.888f, h * 0.052f, 1.0f, 2.6f, true, 43L)
            val near = ridgePath(w, h, h * 0.948f, h * 0.038f, 0.9f, 4.4f, false)
            val draw: DrawScope.() -> Unit = {
                drawCircle(sunHalo, w * 0.38f, sun)
                drawCircle(Color(0xFFFFE9B8), w * 0.07f, sun)
                if (!animated) {
                    val ink = Color(0xFF2A0F30)
                    drawBird(Offset(w * 0.20f, h * 0.36f), 8f * dp, ink.copy(alpha = 0.80f), dp)
                    drawBird(Offset(w * 0.28f, h * 0.33f), 6f * dp, ink.copy(alpha = 0.75f), dp)
                    drawBird(Offset(w * 0.35f, h * 0.38f), 7f * dp, ink.copy(alpha = 0.75f), dp)
                    drawBird(Offset(w * 0.25f, h * 0.41f), 5f * dp, ink.copy(alpha = 0.65f), dp)
                }
                drawPath(farthest, Color(0xFF8A3150).copy(alpha = 0.70f))
                drawPath(far, Color(0xFF6E2548).copy(alpha = 0.96f))
                drawPath(mid, Color(0xFF3D1240))
                drawPath(near, Color(0xFF180A22))
            }
            draw
        }
    )

    /** Indigo to mauve with a thin amber line, early stars and a dark fir line. */
    private fun dusk() = DayTheme(
        title = "Dusk", subtitle = "Indigo, mauve and firs",
        accent = Color(0xFFF6B6E6),
        scheme = darkColorScheme(
            primary = Color(0xFFF6B6E6), onPrimary = Color(0xFF33102A),
            secondary = Color(0xFFBDB2FF), onSecondary = Color(0xFF1A1040),
            tertiary = Color(0xFFF2A27A),
            background = Color(0xFF241F5C), surface = Color(0xFF1A1648), surfaceVariant = Color(0xFF342E78),
            onBackground = Color(0xFFF3EEFF), onSurface = Color(0xFFF3EEFF), outline = Color(0xFF7F74C0)
        ),
        sky = listOf(
            0.00f to Color(0xFF141537), 0.30f to Color(0xFF25226A), 0.52f to Color(0xFF3A2C78), 0.66f to Color(0xFF523A84),
            0.74f to Color(0xFF8A5498), 0.82f to Color(0xFFD6809C), 0.90f to Color(0xFFF2A27A), 1.00f to Color(0xFF120D2A)
        ),
        glows = { w, h -> listOf(halo(Offset(w * 0.5f, h * 0.93f), w * 0.6f, Color(0xFFF2A27A), 0.35f)) },
        scene = { animated ->
            val w = size.width; val h = size.height; val dp = density
            val stars = makeStars(w, h, dp, 77L, 90, 0.46f)
            val farthest = ridgePath(w, h, h * 0.78f, h * 0.040f, 1.9f, 2.0f, false)
            val far = ridgePath(w, h, h * 0.835f, h * 0.050f, 1.1f, 1.4f, false)
            val firs = pineRow(w, h, h * 0.915f, h * 0.062f, 9L)
            val near = ridgePath(w, h, h * 0.962f, h * 0.026f, 0.7f, 3.0f, false)
            val draw: DrawScope.() -> Unit = {
                if (!animated) drawStars(stars)
                for (i in 0 until 4) {
                    drawOval(
                        Color(0xFFE59BD0).copy(alpha = 0.10f),
                        Offset(w * (0.05f + i * 0.24f), h * (0.50f + (i % 2) * 0.06f)),
                        Size(w * 0.46f, h * 0.010f)
                    )
                }
                drawPath(farthest, Color(0xFF4A3A86).copy(alpha = 0.60f))
                drawPath(far, Color(0xFF3C2A6E).copy(alpha = 0.92f))
                mistBand(w, h * 0.82f, h * 0.92f, Color(0xFFF2A27A), 0.22f)
                drawPath(firs, Color(0xFF1E1450))
                drawPath(near, Color(0xFF0C0824))
            }
            draw
        }
    )

    /**
     * Keyhole Arch at Pfeiffer Beach, Big Sur, painted rather than photographed: streaked indigo and rose sky,
     * a crescent moon, rim-lit sea stacks, the last amber light pouring through the arch onto the water.
     */
    private fun blueHour() = DayTheme(
        title = "Blue Hour", subtitle = "Keyhole Arch at twilight",
        accent = Color(0xFFA6D6FF),
        scheme = darkColorScheme(
            primary = Color(0xFFA6D6FF), onPrimary = Color(0xFF041D36),
            secondary = Color(0xFFDCC0EE), onSecondary = Color(0xFF231130),
            tertiary = Color(0xFFF0A860),
            background = Color(0xFF0E1420), surface = Color(0xFF141C2C), surfaceVariant = Color(0xFF212D44),
            onBackground = Color(0xFFEAF3FF), onSurface = Color(0xFFEAF3FF), outline = Color(0xFF5A77A8)
        ),
        sky = listOf(
            0.00f to Color(0xFF0A1030), 0.28f to Color(0xFF172454), 0.48f to Color(0xFF23346E), 0.66f to Color(0xFF34437F),
            0.74f to Color(0xFF6A5F9A), 0.80f to Color(0xFFC98896), 0.86f to Color(0xFFF5B369), 1.00f to Color(0xFF0A0F1A)
        ),
        glows = { w, h -> listOf(halo(Offset(w * 0.52f, h * 0.85f), w * 0.40f, Color(0xFFF2A65A), 0.50f)) },
        scene = { animated ->
            val w = size.width; val h = size.height; val dp = density
            val rnd = Random(5L)
            val stars = makeStars(w, h, dp, 5L, 60, 0.40f)
            val seaY = h * 0.835f
            val arch = Offset(w * 0.52f, h * 0.805f)
            val archGlow = halo(arch, w * 0.34f, Color(0xFFF5B062), 0.80f)

            // Painterly strokes across the sky: long, soft, low-alpha.
            val strokeCols = listOf(Color(0xFFD9A0B8) to 0.10f, Color(0xFF4A5CA8) to 0.16f, Color(0xFFF5B369) to 0.09f)
            val sx = FloatArray(14) { rnd.nextFloat() * w * 0.8f - w * 0.1f }
            val sy = FloatArray(14) { h * (0.20f + rnd.nextFloat() * 0.50f) }
            val sw = FloatArray(14) { w * (0.25f + rnd.nextFloat() * 0.35f) }
            val sh = FloatArray(14) { h * (0.005f + rnd.nextFloat() * 0.008f) }
            val sc = IntArray(14) { rnd.nextInt(strokeCols.size) }

            // Crescent moon
            val moonC = Offset(w * 0.22f, h * 0.12f)
            val moonR = w * 0.034f
            val moonPath = Path.combine(
                PathOperation.Difference,
                Path().apply { addOval(Rect(moonC.x - moonR, moonC.y - moonR, moonC.x + moonR, moonC.y + moonR)) },
                Path().apply {
                    addOval(Rect(moonC.x - moonR * 0.35f, moonC.y - moonR * 1.05f, moonC.x + moonR * 1.65f, moonC.y + moonR * 0.95f))
                }
            )
            val moonHalo = halo(moonC, w * 0.20f, Color(0xFFDDE6FF), 0.35f)

            // Headlands and stacks, lighter the farther they are
            fun poly(vararg pts: Pair<Float, Float>): Path = Path().apply {
                moveTo(w * pts[0].first, h * pts[0].second)
                for (i in 1 until pts.size) lineTo(w * pts[i].first, h * pts[i].second)
                close()
            }
            val headL = poly(0f to 0.84f, 0f to 0.70f, 0.08f to 0.705f, 0.15f to 0.73f, 0.22f to 0.77f, 0.29f to 0.84f)
            val headR = poly(1f to 0.84f, 1f to 0.725f, 0.92f to 0.74f, 0.86f to 0.77f, 0.81f to 0.84f)
            val stackL = poly(0.12f to 0.84f, 0.15f to 0.775f, 0.18f to 0.738f, 0.205f to 0.722f, 0.23f to 0.76f, 0.25f to 0.80f, 0.27f to 0.84f)
            val stackR = poly(0.80f to 0.84f, 0.82f to 0.80f, 0.845f to 0.785f, 0.865f to 0.805f, 0.89f to 0.84f)
            val keyhole = poly(
                0.34f to 0.84f, 0.385f to 0.78f, 0.425f to 0.725f, 0.46f to 0.69f, 0.50f to 0.668f, 0.545f to 0.678f,
                0.585f to 0.705f, 0.62f to 0.74f, 0.66f to 0.78f, 0.70f to 0.84f
            ).apply {
                moveTo(w * 0.485f, h * 0.842f)
                lineTo(w * 0.490f, h * 0.805f)
                quadraticBezierTo(w * 0.520f, h * 0.765f, w * 0.550f, h * 0.805f)
                lineTo(w * 0.555f, h * 0.842f)
                close()
                fillType = PathFillType.EvenOdd
            }
            val rim = poly(0.50f to 0.668f, 0.545f to 0.678f, 0.585f to 0.705f, 0.62f to 0.74f, 0.66f to 0.78f, 0.648f to 0.782f, 0.612f to 0.745f, 0.578f to 0.712f, 0.543f to 0.686f)

            val wet = ridgePath(w, h, h * 0.918f, h * 0.014f, 0.8f, 1.8f, false)
            val sand = ridgePath(w, h, h * 0.945f, h * 0.020f, 0.9f, 3.6f, false)
            val dark = ridgePath(w, h, h * 0.985f, h * 0.012f, 0.7f, 0.9f, false)
            val glintX = FloatArray(40) { rnd.nextFloat() }
            val glintY = FloatArray(40) { rnd.nextFloat().pow(1.4f) }
            val glintL = FloatArray(40) { (8f + rnd.nextFloat() * 18f) * dp }

            val draw: DrawScope.() -> Unit = {
                if (!animated) drawStars(stars, Color(0xFFDCE8FF))
                for (i in 0 until 14) {
                    val (c, a) = strokeCols[sc[i]]
                    drawOval(c.copy(alpha = a), Offset(sx[i], sy[i]), Size(sw[i], sh[i]))
                }
                drawCircle(moonHalo, w * 0.20f, moonC)
                drawPath(moonPath, Color(0xFFF3EAD8))

                // sea
                drawRect(
                    Brush.verticalGradient(listOf(Color(0xFF2A3E78), Color(0xFF16224A), Color(0xFF0E1630)), seaY, h * 0.93f),
                    Offset(0f, seaY), Size(w, h * 0.10f)
                )
                drawPath(headL, Color(0xFF1B2A5C).copy(alpha = 0.90f))
                drawPath(headR, Color(0xFF1B2A5C).copy(alpha = 0.90f))
                mistBand(w, h * 0.77f, h * 0.84f, Color(0xFF9AB0E0), 0.22f)

                // light through the arch: glow, fan of rays, and the golden path on the water
                drawCircle(archGlow, w * 0.34f, arch)
                for (k in 0 until 9) {
                    val a = (62f + k * 7f) * PI.toFloat() / 180f
                    val ray = Path().apply {
                        moveTo(arch.x, arch.y)
                        lineTo(arch.x + cos(a - 0.05f) * h * 0.55f, arch.y + sin(a - 0.05f) * h * 0.55f)
                        lineTo(arch.x + cos(a + 0.05f) * h * 0.55f, arch.y + sin(a + 0.05f) * h * 0.55f)
                        close()
                    }
                    drawPath(ray, Color(0xFFF5B062).copy(alpha = 0.07f))
                }
                val pathTrap = Path().apply {
                    moveTo(w * 0.495f, seaY); lineTo(w * 0.545f, seaY); lineTo(w * 0.70f, h * 0.93f); lineTo(w * 0.34f, h * 0.93f); close()
                }
                drawPath(
                    pathTrap,
                    Brush.verticalGradient(
                        listOf(Color(0xFFF5B062).copy(alpha = 0.50f), Color(0xFFE08E45).copy(alpha = 0.16f), Color.Transparent),
                        seaY, h * 0.93f
                    )
                )
                for (i in 0 until 40) {
                    val t = glintY[i]
                    val y = seaY + t * h * 0.09f
                    val half = (w * 0.025f) + t * w * 0.16f
                    val x = w * 0.52f + (glintX[i] - 0.5f) * 2f * half
                    drawLine(Color(0xFFFFD49A).copy(alpha = 0.55f - t * 0.3f), Offset(x - glintL[i] / 2f, y), Offset(x + glintL[i] / 2f, y), 1.3f * dp, StrokeCap.Round)
                }

                // stacks, then the keyhole rock with its rim light
                drawPath(stackL, Color(0xFF0E1632))
                drawPath(stackR, Color(0xFF0E1632))
                drawPath(keyhole, Color(0xFF070B18))
                drawPath(rim, Color(0xFFE39A6A).copy(alpha = 0.50f))
                for (i in 0 until 4) {
                    val y = seaY + h * (0.012f + i * 0.013f)
                    drawLine(Color(0xFFA8C6EC).copy(alpha = 0.26f - i * 0.045f), Offset(w * (0.06f + i * 0.05f), y), Offset(w * (0.94f - i * 0.04f), y), 1.4f * dp, StrokeCap.Round)
                }

                if (!animated) {
                    drawBird(Offset(w * 0.30f, h * 0.60f), 6f * dp, Color(0xFFDCE6FF).copy(alpha = 0.75f), dp)
                    drawBird(Offset(w * 0.37f, h * 0.57f), 5f * dp, Color(0xFFDCE6FF).copy(alpha = 0.70f), dp)
                    drawBird(Offset(w * 0.33f, h * 0.63f), 4f * dp, Color(0xFFDCE6FF).copy(alpha = 0.65f), dp)
                }

                // wet shore and manganese-purple sand, with the tide drawing lines in it
                drawPath(wet, Color(0xFF2A2646).copy(alpha = 0.92f))
                drawPath(sand, Color(0xFF241B40))
                for (k in 0 until 6) {
                    val y0 = h * (0.955f + k * 0.006f)
                    val curve = Path().apply {
                        moveTo(w * (0.02f + k * 0.03f), y0)
                        quadraticBezierTo(w * (0.35f + k * 0.04f), y0 - h * 0.010f, w * (0.70f + k * 0.04f), y0 + h * 0.002f)
                    }
                    drawPath(curve, Color(0xFF6A5A9A).copy(alpha = 0.18f), style = Stroke(1.2f * dp, cap = StrokeCap.Round))
                }
                drawOval(Color(0xFFF0A860).copy(alpha = 0.40f), Offset(w * 0.22f, h * 0.953f), Size(w * 0.20f, h * 0.008f))
                drawPath(dark, Color(0xFF130E26))
            }
            draw
        }
    )

    /** A lotus pond in white light. A light theme: the text is black. */
    private fun daylight() = DayTheme(
        title = "Daylight", subtitle = "Lotus pond, dark text",
        accent = Color(0xFFA81B58),
        scheme = lightColorScheme(
            primary = Color(0xFFA81B58), onPrimary = Color.White,
            secondary = Color(0xFF0C6560), onSecondary = Color.White,
            tertiary = Color(0xFF7A5200),
            background = Color(0xFFE4F1FA), surface = Color(0xFFF6FAFC), surfaceVariant = Color(0xFFDCEBF3),
            onBackground = Color(0xFF101418), onSurface = Color(0xFF101418), onSurfaceVariant = Color(0xFF2B3640),
            outline = Color(0xFF6B7F8C)
        ),
        sky = listOf(
            0.00f to Color(0xFFCFE7F7), 0.35f to Color(0xFFE4F1FA), 0.65f to Color(0xFFF4FAFD),
            0.80f to Color(0xFFFFFFFF), 1.00f to Color(0xFFCFE9EE)
        ),
        glows = { w, h -> listOf(halo(Offset(w * 0.78f, h * 0.12f), w * 0.50f, Color.White, 0.70f)) },
        scene = { animated ->
            val w = size.width; val h = size.height; val dp = density
            val rnd = Random(21L)
            val sun = Offset(w * 0.78f, h * 0.12f)
            val water = Color(0xFFBFE3E4)
            val waterTop = h * 0.735f
            val puffs = listOf(
                Triple(0.18f, 0.12f, 0.10f), Triple(0.55f, 0.20f, 0.13f), Triple(0.30f, 0.33f, 0.09f),
                Triple(0.85f, 0.40f, 0.10f), Triple(0.10f, 0.52f, 0.12f), Triple(0.62f, 0.58f, 0.08f)
            )
            val hillFar = ridgePath(w, h, h * 0.700f, h * 0.030f, 1.4f, 0.6f, false)
            val hillNear = ridgePath(w, h, h * 0.728f, h * 0.024f, 1.0f, 2.2f, false)
            // pads: (x, y, size) in screen fractions, far ones smaller and higher
            val pads = List(26) {
                val t = rnd.nextFloat()
                Triple(rnd.nextFloat(), 0.75f + t * 0.23f, 0.018f + t * 0.050f)
            }.sortedBy { it.second }
            val sparkles = List(34) { Offset(rnd.nextFloat() * w, h * (0.10f + rnd.nextFloat() * 0.85f)) }
            val draw: DrawScope.() -> Unit = {
                drawCircle(Color.White, w * 0.045f, sun)
                drawCircle(Color.White.copy(alpha = 0.55f), w * 0.07f, sun, style = Stroke(1.5f * dp))
                if (!animated) {
                    for ((cx, cy, s) in puffs) discCloud(Offset(w * cx, h * cy), w * s, Color.White.copy(alpha = 0.92f))
                }
                drawPath(hillFar, Color(0xFFDCE8F2))
                drawPath(hillNear, Color(0xFFCADCEB))
                mistBand(w, h * 0.70f, h * 0.78f, Color.White, 0.55f)

                // the pond
                drawRect(
                    Brush.verticalGradient(listOf(Color(0xFFD9EFF2), Color(0xFFBFE3E4), Color(0xFFA9D6D8)), waterTop, h),
                    Offset(0f, waterTop), Size(w, h - waterTop)
                )
                for (i in 0 until 7) {
                    val y = waterTop + (h - waterTop) * (0.08f + i * 0.12f)
                    drawLine(Color.White.copy(alpha = 0.35f), Offset(w * (0.05f + (i % 3) * 0.3f), y), Offset(w * (0.30f + (i % 3) * 0.3f), y), 1.4f * dp, StrokeCap.Round)
                }
                for ((px, py, ps) in pads) {
                    val shade = if (py > 0.88f) Color(0xFF5FAE86) else Color(0xFF86C5A0)
                    lilyPad(Offset(w * px, h * py), w * ps, shade, water)
                }
                // far, middle and near lotuses on their stems
                fun flower(fx: Float, fy: Float, size: Float, stem: Float) {
                    val base = Offset(w * fx, h * fy)
                    drawLine(Color(0xFF4E9A74).copy(alpha = 0.85f), base, Offset(base.x - size * 0.05f, base.y + stem), size * 0.045f, StrokeCap.Round)
                    lotus(base.x, base.y, size, dp)
                }
                flower(0.12f, 0.790f, w * 0.040f, h * 0.02f)
                flower(0.40f, 0.780f, w * 0.034f, h * 0.02f)
                flower(0.63f, 0.795f, w * 0.042f, h * 0.02f)
                flower(0.90f, 0.785f, w * 0.036f, h * 0.02f)
                flower(0.50f, 0.860f, w * 0.075f, h * 0.04f)
                flower(0.86f, 0.880f, w * 0.085f, h * 0.05f)
                flower(0.20f, 0.915f, w * 0.120f, h * 0.06f)
                flower(0.72f, 0.950f, w * 0.150f, h * 0.06f)
                // a bud beside the big one
                drawLine(Color(0xFF4E9A74), Offset(w * 0.34f, h * 1.0f), Offset(w * 0.345f, h * 0.905f), w * 0.006f, StrokeCap.Round)
                drawOval(Color(0xFFF2A7C3), Offset(w * 0.330f, h * 0.870f), Size(w * 0.030f, h * 0.036f))
                // white sparkle everywhere
                sparkles.forEachIndexed { i, p ->
                    if (!animated || i % 2 == 0) sparkle(p, (3f + (i % 3) * 1.5f) * dp, 0.9f * dp, 0.75f)
                }
            }
            draw
        }
    )

    /** A calm city at night: a suspension bridge across dark water, a small skyline behind it, a pale moon. */
    private fun night() = DayTheme(
        title = "Night", subtitle = "A calm city and its bridge",
        accent = Color(0xFFB8C7FF),
        scheme = darkColorScheme(
            primary = Color(0xFFB8C7FF), onPrimary = Color(0xFF0E1640),
            secondary = Color(0xFF8FBBFF), onSecondary = Color(0xFF04142E),
            tertiary = Color(0xFFD6E4FF),
            background = Color(0xFF05081A), surface = Color(0xFF0A1028), surfaceVariant = Color(0xFF141C3C),
            onBackground = Color(0xFFE6ECFF), onSurface = Color(0xFFE6ECFF), outline = Color(0xFF33407A)
        ),
        sky = listOf(0.00f to Color(0xFF04070F), 0.45f to Color(0xFF0A1226), 0.72f to Color(0xFF121D3C), 1.00f to Color(0xFF070B18)),
        glows = { w, h -> listOf(halo(Offset(w * 0.78f, h * 0.14f), w * 0.50f, Color(0xFFC8D4FF), 0.20f)) },
        scene = { animated ->
            val w = size.width; val h = size.height; val dp = density
            val stars = makeStars(w, h, dp, 99L, 70, 0.55f)
            val moon = Offset(w * 0.78f, h * 0.14f)
            val moonHalo = halo(moon, w * 0.26f, Color(0xFFDDE6FF), 0.40f)
            val farHills = ridgePath(w, h, h * 0.795f, h * 0.030f, 1.3f, 0.7f, false)
            val city = skyline(w, h, h * 0.805f, h * 0.016f, h * 0.062f, w * 0.018f, w * 0.045f, 5L, dp, 0.12f)
            val waterY = h * 0.84f
            val deckY = h * 0.822f
            val topY = h * 0.628f
            val t1 = w * 0.27f
            val t2 = w * 0.73f
            val rust = Color(0xFF6B2F34)
            val bank = ridgePath(w, h, h * 0.968f, h * 0.012f, 0.7f, 2.0f, false)
            val draw: DrawScope.() -> Unit = {
                if (!animated) drawStars(stars, Color(0xFFDCE6FF))
                drawCircle(moonHalo, w * 0.26f, moon)
                drawCircle(Color(0xFFEFF3FF), w * 0.038f, moon)
                drawCircle(Color(0xFF9FB0DD).copy(alpha = 0.22f), w * 0.009f, Offset(moon.x - w * 0.014f, moon.y - w * 0.008f))
                drawPath(farHills, Color(0xFF0C152B))
                drawPath(city.path, Color(0xFF101B38))
                city.windows.forEach { drawRect(Color(0xFFF2C879).copy(alpha = 0.42f), it, Size(2f * dp, 3f * dp)) }

                // water, with the moon and the deck lights laid on it
                drawRect(
                    Brush.verticalGradient(listOf(Color(0xFF0F1C3A), Color(0xFF060A16)), waterY, h),
                    Offset(0f, waterY), Size(w, h - waterY)
                )
                for (i in 0 until 7) {
                    val y = waterY + (h - waterY) * (0.04f + i * 0.08f)
                    val half = w * (0.03f + i * 0.012f)
                    drawLine(Color(0xFFDDE6FF).copy(alpha = 0.22f - i * 0.025f), Offset(moon.x - half, y), Offset(moon.x + half, y), 1.4f * dp, StrokeCap.Round)
                }

                // the bridge
                fun tower(x: Float) {
                    val gap = w * 0.016f
                    val leg = w * 0.011f
                    drawRect(rust, Offset(x - gap - leg / 2f, topY), Size(leg, waterY + h * 0.012f - topY))
                    drawRect(rust, Offset(x + gap - leg / 2f, topY), Size(leg, waterY + h * 0.012f - topY))
                    for (f in listOf(0.14f, 0.40f, 0.66f)) {
                        drawRect(rust, Offset(x - gap - leg / 2f, topY + (deckY - topY) * f), Size(gap * 2f + leg, 3f * dp))
                    }
                    drawRect(rust, Offset(x - gap - leg, topY - 3f * dp), Size(gap * 2f + leg * 2f, 4f * dp))
                    drawCircle(Color(0xFFFF5A5A).copy(alpha = 0.85f), 2.2f * dp, Offset(x, topY - 6f * dp))
                    drawCircle(Brush.radialGradient(listOf(Color(0xFFFF5A5A).copy(alpha = 0.35f), Color.Transparent), Offset(x, topY - 6f * dp), 14f * dp), 14f * dp, Offset(x, topY - 6f * dp))
                }
                val a0 = Offset(-w * 0.05f, deckY - 4f * dp)
                val a1 = Offset(w * 1.05f, deckY - 4f * dp)
                val p1 = Offset(t1, topY)
                val p2 = Offset(t2, topY)
                val cC = Offset(w * 0.5f, h * 0.975f)
                val cL = Offset(t1 * 0.35f, deckY - h * 0.012f)
                val cR = Offset(t2 + (w * 1.05f - t2) * 0.65f, deckY - h * 0.012f)
                val cable = Stroke(width = 2f * dp, cap = StrokeCap.Round)
                drawPath(Path().apply { moveTo(a0.x, a0.y); quadraticBezierTo(cL.x, cL.y, p1.x, p1.y) }, rust, style = cable)
                drawPath(Path().apply { moveTo(p1.x, p1.y); quadraticBezierTo(cC.x, cC.y, p2.x, p2.y) }, rust, style = cable)
                drawPath(Path().apply { moveTo(p2.x, p2.y); quadraticBezierTo(cR.x, cR.y, a1.x, a1.y) }, rust, style = cable)
                for (i in 1 until 44) {
                    val t = i / 44f
                    val c = quad(p1, cC, p2, t)
                    drawLine(rust.copy(alpha = 0.40f), c, Offset(c.x, deckY), 0.9f * dp)
                }
                for (i in 1 until 12) {
                    val t = i / 12f
                    val l = quad(a0, cL, p1, t)
                    drawLine(rust.copy(alpha = 0.40f), l, Offset(l.x, deckY), 0.9f * dp)
                    val r = quad(p2, cR, a1, t)
                    drawLine(rust.copy(alpha = 0.40f), r, Offset(r.x, deckY), 0.9f * dp)
                }
                tower(t1)
                tower(t2)
                drawRect(Color(0xFF1B2342), Offset(0f, deckY), Size(w, 4f * dp))
                var x = 6f * dp
                while (x < w) {
                    drawCircle(Color(0xFFFFC878).copy(alpha = 0.50f), 1.1f * dp, Offset(x, deckY - 1f * dp))
                    if (((x / (12f * dp)).toInt() % 2) == 0) {
                        drawLine(Color(0xFFFFC878).copy(alpha = 0.16f), Offset(x, waterY + 2f * dp), Offset(x, waterY + 16f * dp), 1.2f * dp)
                    }
                    x += 12f * dp
                }
                drawPath(bank, Color(0xFF04070F))
            }
            draw
        }
    )

    /** Where Oasis's setting sun sits: just above the crest of the far dune, so the dune bites into it. */
    internal fun oasisSun(w: Float, h: Float): Offset =
        Offset(w * 0.30f, ridgeYAt(w, h, h * 0.70f, h * 0.055f, 1.5f, 0.8f, w * 0.30f) - h * 0.018f)

    /** The cottage's centre and the width the Oasis scene and its animation both use. */
    internal fun oasisCottage(w: Float, h: Float, dp: Float): Pair<Offset, Float> {
        val x = w * 0.64f
        return Offset(x, ridgeYAt(w, h, h * 0.77f, h * 0.065f, 1.1f, 2.4f, x) + 3f * dp) to w * 0.11f
    }

    /**
     * Blue dusk and sunburnt dunes, stacked tall so the view climbs the screen, with palms around a still
     * pond and a ruined (but roofed) cottage on the dune behind them.
     */
    private fun oasis() = DayTheme(
        title = "Oasis", subtitle = "Towering dunes, palms and a ruined cottage",
        accent = Color(0xFFF8C08A),
        scheme = darkColorScheme(
            primary = Color(0xFFF8C08A), onPrimary = Color(0xFF3A1F08),
            secondary = Color(0xFFFFB488), onSecondary = Color(0xFF3A1A06),
            tertiary = Color(0xFF7FD6C8),
            background = Color(0xFF1A1F3A), surface = Color(0xFF141A33), surfaceVariant = Color(0xFF2A3150),
            onBackground = Color(0xFFFFF3E6), onSurface = Color(0xFFFFF3E6), outline = Color(0xFF8A7A7A)
        ),
        // The orange band now sits behind the high far dune instead of near the bottom of the screen.
        sky = listOf(
            0.00f to Color(0xFF17284A), 0.18f to Color(0xFF1F3262), 0.34f to Color(0xFF2C3E74), 0.48f to Color(0xFF373F76),
            0.56f to Color(0xFF5A4676), 0.63f to Color(0xFFD9784F), 0.70f to Color(0xFFF0A862), 1.00f to Color(0xFF1A1428)
        ),
        glows = { w, h -> listOf(halo(Offset(w * 0.30f, h * 0.66f), w * 0.60f, Color(0xFFF0A05A), 0.40f)) },
        scene = { animated ->
            val w = size.width; val h = size.height; val dp = density
            val stars = makeStars(w, h, dp, 14L, 46, 0.45f)
            val sun = oasisSun(w, h)
            val sunHalo = halo(sun, w * 0.36f, Color(0xFFF0A862), 0.60f)
            val farDune = ridgePath(w, h, h * 0.70f, h * 0.055f, 1.5f, 0.8f, false)
            val dune2 = ridgePath(w, h, h * 0.77f, h * 0.065f, 1.1f, 2.4f, false)
            val dune3 = ridgePath(w, h, h * 0.86f, h * 0.070f, 0.8f, 4.2f, false)
            val ground = ridgePath(w, h, h * 0.975f, h * 0.020f, 0.7f, 1.0f, false)
            val (cot, cotW) = oasisCottage(w, h, dp)
            // Sunburnt browns that sink into the dusk.
            val farBrush = Brush.verticalGradient(listOf(Color(0xFFB37140), Color(0xFF7B4B2B)), h * 0.62f, h * 0.74f)
            val d2Brush = Brush.verticalGradient(listOf(Color(0xFF9A6034), Color(0xFF5E3A24)), h * 0.68f, h * 0.82f)
            val d3Brush = Brush.verticalGradient(listOf(Color(0xFF6E442A), Color(0xFF2E2030)), h * 0.76f, h * 0.92f)
            val draw: DrawScope.() -> Unit = {
                if (!animated) drawStars(stars, Color(0xFFDCE4FF))
                drawCircle(sunHalo, w * 0.36f, sun)
                drawCircle(Color(0xFFFFE3B8), w * 0.045f, sun)
                drawPath(farDune, farBrush)
                val camelInk = Color(0xFF2A1826)
                for ((cx, s) in listOf(0.10f to 11f, 0.15f to 10f, 0.20f to 11f)) {
                    camel(w * cx, ridgeYAt(w, h, h * 0.70f, h * 0.055f, 1.5f, 0.8f, w * cx) + 2f * dp, s * dp, camelInk)
                }
                mistBand(w, h * 0.62f, h * 0.74f, Color(0xFFF0A862), 0.28f)
                drawPath(dune2, d2Brush)
                ruinedCottage(cot, cotW)
                mistBand(w, h * 0.78f, h * 0.90f, Color(0xFF1A1428), 0.30f)
                drawPath(dune3, d3Brush)
                // the still pond, taking the sky's colours
                val pondTop = h * 0.912f
                drawOval(
                    Brush.verticalGradient(listOf(Color(0xFFF0A862), Color(0xFF2A8FA0)), pondTop, pondTop + h * 0.028f),
                    Offset(w * 0.20f, pondTop), Size(w * 0.62f, h * 0.028f)
                )
                for (i in 0 until 3) {
                    drawLine(
                        Color.White.copy(alpha = 0.35f),
                        Offset(w * (0.30f + i * 0.10f), pondTop + h * (0.008f + i * 0.005f)),
                        Offset(w * (0.40f + i * 0.10f), pondTop + h * (0.008f + i * 0.005f)),
                        1.4f * dp, StrokeCap.Round
                    )
                }
                // palms in front of the cottage
                val ink = Color(0xFF191528)
                drawPalm(Offset(w * 0.28f, pondTop + h * 0.012f), h * 0.115f, -w * 0.020f, ink, dp)
                drawPalm(Offset(w * 0.57f, pondTop + h * 0.006f), h * 0.130f, w * 0.018f, ink, dp)
                drawPalm(Offset(w * 0.74f, pondTop + h * 0.012f), h * 0.150f, w * 0.030f, ink, dp)
                drawPath(ground, Color(0xFF191528))
                drawPalm(Offset(w * 0.92f, h * 0.985f), h * 0.20f, -w * 0.045f, Color(0xFF0F0816), dp)
                drawPalm(Offset(w * 0.06f, h * 0.99f), h * 0.15f, w * 0.030f, Color(0xFF0F0816), dp)
            }
            draw
        }
    )

    /** A Japanese garden in blossom: a pond, a vermilion arched bridge, a stone lantern, a pagoda, cherry trees. Light theme. */
    private fun spring() = DayTheme(
        title = "Spring", subtitle = "Cherry blossom garden",
        accent = Color(0xFFA8245C),
        scheme = lightColorScheme(
            primary = Color(0xFFA8245C), onPrimary = Color.White,
            secondary = Color(0xFF1F6A45), onSecondary = Color.White,
            tertiary = Color(0xFF7A5200),
            background = Color(0xFFDCEEF8), surface = Color(0xFFF7F1F5), surfaceVariant = Color(0xFFEBDDE6),
            onBackground = Color(0xFF1C1420), onSurface = Color(0xFF1C1420), onSurfaceVariant = Color(0xFF3D2F3F),
            outline = Color(0xFF7A6577)
        ),
        sky = listOf(
            0.00f to Color(0xFFBFE3F5), 0.35f to Color(0xFFDCEEF8), 0.62f to Color(0xFFF7E3EC),
            0.80f to Color(0xFFFDEFE3), 1.00f to Color(0xFFCDE8C0)
        ),
        glows = { w, h ->
            listOf(
                halo(Offset(w * 0.85f, h * 0.12f), w * 0.60f, Color(0xFFFFF3D6), 0.60f),
                halo(Offset(w * 0.20f, h * 0.60f), w * 0.50f, Color(0xFFFFC2D8), 0.30f)
            )
        },
        scene = { animated ->
            val w = size.width; val h = size.height; val dp = density
            val rnd = Random(31L)
            val waterY = h * 0.805f
            val puffs = listOf(Triple(0.20f, 0.10f, 0.10f), Triple(0.62f, 0.17f, 0.12f), Triple(0.38f, 0.30f, 0.08f), Triple(0.88f, 0.34f, 0.09f))
            val fuji = Path().apply {
                moveTo(w * 0.36f, h * 0.735f)
                lineTo(w * 0.58f, h * 0.60f)
                lineTo(w * 0.68f, h * 0.535f)
                lineTo(w * 0.73f, h * 0.532f)
                lineTo(w * 0.83f, h * 0.60f)
                lineTo(w * 1.08f, h * 0.735f)
                close()
            }
            val cap = Path().apply {
                moveTo(w * 0.655f, h * 0.552f); lineTo(w * 0.68f, h * 0.535f); lineTo(w * 0.73f, h * 0.532f); lineTo(w * 0.762f, h * 0.556f)
                lineTo(w * 0.735f, h * 0.548f); lineTo(w * 0.715f, h * 0.562f); lineTo(w * 0.70f, h * 0.548f); lineTo(w * 0.678f, h * 0.563f); close()
            }
            val hillsFar = ridgePath(w, h, h * 0.735f, h * 0.026f, 1.6f, 0.9f, false)
            val hillsNear = ridgePath(w, h, h * 0.762f, h * 0.022f, 1.1f, 2.5f, false)
            val grass = ridgePath(w, h, h * 0.955f, h * 0.016f, 0.8f, 4.3f, false)
            val meadow = ridgePath(w, h, h * 0.985f, h * 0.010f, 0.9f, 1.2f, false)
            val groundPetals = List(70) { Offset(rnd.nextFloat() * w, h * (0.935f + rnd.nextFloat() * 0.06f)) }
            val airPetals = List(34) {
                floatArrayOf(rnd.nextFloat() * w, rnd.nextFloat() * h * 0.80f, rnd.nextFloat() * 180f, 3f + rnd.nextFloat() * 3f)
            }

            val draw: DrawScope.() -> Unit = {
                if (!animated) for ((cx, cy, s) in puffs) discCloud(Offset(w * cx, h * cy), w * s, Color.White.copy(alpha = 0.85f))
                drawPath(fuji, Color(0xFFB7CBE2).copy(alpha = 0.85f))
                drawPath(cap, Color.White.copy(alpha = 0.92f))
                drawPath(hillsFar, Color(0xFFC9DDEB))
                // a five-tier pagoda on the far hill
                run {
                    val bx = w * 0.17f
                    val by = h * 0.728f
                    val ink = Color(0xFF9FB0C9)
                    for (i in 0 until 5) {
                        val tw = w * (0.050f - i * 0.006f)
                        val y = by - i * h * 0.0105f
                        drawRect(ink, Offset(bx - tw * 0.32f, y - h * 0.0075f), Size(tw * 0.64f, h * 0.0075f))
                        val roof = Path().apply {
                            moveTo(bx - tw * 0.62f, y - h * 0.0075f); lineTo(bx, y - h * 0.0128f); lineTo(bx + tw * 0.62f, y - h * 0.0075f)
                            lineTo(bx + tw * 0.5f, y - h * 0.0058f); lineTo(bx - tw * 0.5f, y - h * 0.0058f); close()
                        }
                        drawPath(roof, ink)
                    }
                    drawLine(ink, Offset(bx, by - 5 * h * 0.0105f), Offset(bx, by - 5 * h * 0.0105f - h * 0.012f), 1.4f * dp)
                }
                drawPath(hillsNear, Color(0xFFB4DCBD))
                mistBand(w, h * 0.74f, h * 0.80f, Color.White, 0.45f)

                // far shore: small blossom trees
                for (i in 0 until 9) {
                    val x = w * (0.04f + i * 0.115f)
                    drawRect(Color(0xFF6B4A3E), Offset(x - 1f * dp, h * 0.762f), Size(2f * dp, h * 0.014f))
                    blossoms(Offset(x, h * 0.754f), w * 0.028f, h * 0.012f, 9, 100L + i, dp * 0.7f)
                }

                // the pond
                drawRect(
                    Brush.verticalGradient(listOf(Color(0xFFD6EBF3), Color(0xFFE9E3EE), Color(0xFFCFE6EC)), waterY - h * 0.03f, h * 0.915f),
                    Offset(0f, waterY - h * 0.03f), Size(w, h * 0.145f)
                )
                drawOval(Color(0xFFF6C6D8).copy(alpha = 0.45f), Offset(w * 0.06f, h * 0.835f), Size(w * 0.34f, h * 0.020f))
                drawOval(Color(0xFFF6C6D8).copy(alpha = 0.40f), Offset(w * 0.62f, h * 0.860f), Size(w * 0.36f, h * 0.020f))

                // the arched bridge, with its reflection
                val b0 = Offset(w * 0.33f, waterY)
                val bc = Offset(w * 0.515f, h * 0.715f)
                val b1 = Offset(w * 0.70f, waterY)
                val vermilion = Color(0xFFD94B3F)
                val refl = Path().apply { moveTo(b0.x, b0.y); quadraticBezierTo(bc.x, 2f * waterY - bc.y, b1.x, b1.y) }
                drawPath(refl, vermilion.copy(alpha = 0.30f), style = Stroke(5f * dp, cap = StrokeCap.Round))
                val deck = Path().apply { moveTo(b0.x, b0.y); quadraticBezierTo(bc.x, bc.y, b1.x, b1.y) }
                drawPath(deck, vermilion, style = Stroke(7f * dp, cap = StrokeCap.Round))
                val rail = Path().apply { moveTo(b0.x, b0.y - 14f * dp); quadraticBezierTo(bc.x, bc.y - 14f * dp, b1.x, b1.y - 14f * dp) }
                drawPath(rail, Color(0xFFB83A30), style = Stroke(2.4f * dp, cap = StrokeCap.Round))
                for (i in 0..8) {
                    val p = quad(b0, bc, b1, i / 8f)
                    drawLine(Color(0xFFB83A30), p, Offset(p.x, p.y - 14f * dp), 2f * dp)
                }
                // stone lantern on the right shore
                run {
                    val lx = w * 0.865f
                    val ly = h * 0.815f
                    val stone = Color(0xFF8C8A8F)
                    drawRect(stone, Offset(lx - w * 0.020f, ly - h * 0.006f), Size(w * 0.040f, h * 0.006f))
                    drawRect(stone, Offset(lx - w * 0.006f, ly - h * 0.030f), Size(w * 0.012f, h * 0.024f))
                    drawRect(stone, Offset(lx - w * 0.016f, ly - h * 0.036f), Size(w * 0.032f, h * 0.006f))
                    drawRect(Color(0xFFFFE9B0), Offset(lx - w * 0.009f, ly - h * 0.0475f), Size(w * 0.018f, h * 0.0115f))
                    val roof = Path().apply { moveTo(lx - w * 0.024f, ly - h * 0.0475f); lineTo(lx, ly - h * 0.060f); lineTo(lx + w * 0.024f, ly - h * 0.0475f); close() }
                    drawPath(roof, stone)
                    drawCircle(stone, w * 0.004f, Offset(lx, ly - h * 0.0625f))
                }

                // the second cherry tree, mid right
                val t2 = Path().apply { moveTo(w * 0.93f, h * 0.88f); quadraticBezierTo(w * 0.90f, h * 0.76f, w * 0.80f, h * 0.70f) }
                drawPath(t2, Color(0xFF4B3329), style = Stroke(8f * dp, cap = StrokeCap.Round))
                drawPath(Path().apply { moveTo(w * 0.86f, h * 0.76f); quadraticBezierTo(w * 0.90f, h * 0.70f, w * 0.97f, h * 0.68f) }, Color(0xFF4B3329), style = Stroke(5f * dp, cap = StrokeCap.Round))
                blossoms(Offset(w * 0.84f, h * 0.665f), w * 0.17f, h * 0.045f, 95, 7L, dp)
                blossoms(Offset(w * 0.96f, h * 0.675f), w * 0.10f, h * 0.035f, 50, 8L, dp)

                drawPath(grass, Color(0xFFBFE2B2))
                drawPath(meadow, Color(0xFFA7D69A))

                // the big cherry tree, foreground left, canopy kept below the header
                val trunk = Path().apply { moveTo(-w * 0.02f, h * 1.0f); quadraticBezierTo(w * 0.06f, h * 0.80f, w * 0.12f, h * 0.60f) }
                drawPath(trunk, Color(0xFF4B3329), style = Stroke(16f * dp, cap = StrokeCap.Round))
                for ((x1, y1, x2, y2) in listOf(
                    listOf(0.12f, 0.60f, 0.32f, 0.53f), listOf(0.12f, 0.62f, 0.00f, 0.52f), listOf(0.13f, 0.58f, 0.24f, 0.44f)
                )) {
                    drawPath(
                        Path().apply { moveTo(w * x1, h * y1); quadraticBezierTo(w * (x1 + x2) / 2f, h * (y1 + y2) / 2f - h * 0.02f, w * x2, h * y2) },
                        Color(0xFF4B3329), style = Stroke(8f * dp, cap = StrokeCap.Round)
                    )
                }
                blossoms(Offset(w * 0.20f, h * 0.505f), w * 0.30f, h * 0.075f, 170, 11L, dp)
                blossoms(Offset(w * 0.30f, h * 0.535f), w * 0.16f, h * 0.045f, 70, 12L, dp)
                blossoms(Offset(w * 0.05f, h * 0.525f), w * 0.13f, h * 0.05f, 60, 13L, dp)
                // petals on the grass and in the air
                for (p in groundPetals) drawOval(Color(0xFFFFB6CF).copy(alpha = 0.85f), p, Size(5f * dp, 2.6f * dp))
                if (!animated) {
                    for (p in airPetals) {
                        rotate(p[2], Offset(p[0], p[1])) {
                            drawOval(Color(0xFFF8B6CC).copy(alpha = 0.65f), Offset(p[0], p[1]), Size(p[3] * 2f * dp, p[3] * 1.1f * dp))
                        }
                    }
                }
            }
            draw
        }
    )

    /** Where Canyon's sun sits: huge and low, half sunk behind the far dunes. Shared with the animation. */
    internal fun sandsSun(w: Float, h: Float): Offset = Offset(w * 0.68f, h * 0.628f)

    private class Dunes(val lit: Path, val shade: Path)

    /**
     * A layer of sharp-crested dunes lit from the right: each crest has a long, gently curving sunlit slope on its
     * right and a short straight slip face in shadow on its left. [xs]/[ys] are the crests (fractions of the
     * screen), [drop] how far the valleys sink below the lower neighbouring crest.
     */
    private fun duneLayer(w: Float, h: Float, xs: List<Float>, ys: List<Float>, drop: Float, bottom: Float): Dunes {
        val lit = Path()
        val shade = Path()
        val bottomY = h * bottom
        val n = xs.size
        lit.moveTo(w * xs[0], bottomY)
        lit.lineTo(w * xs[0], h * ys[0])
        for (i in 0 until n - 1) {
            val ax = w * xs[i]; val ay = h * ys[i]
            val bx = w * xs[i + 1]; val by = h * ys[i + 1]
            val vx = ax + 0.62f * (bx - ax)
            val vy = max(ay, by) + h * drop
            lit.quadraticBezierTo(ax + 0.40f * (vx - ax), ay + 0.10f * (vy - ay), vx, vy)
            lit.lineTo(bx, by) // the slip face: straight and sharp
            shade.moveTo(vx, vy)
            shade.lineTo(bx, by)
            shade.lineTo(bx, bottomY)
            shade.lineTo(vx + 0.25f * (bx - vx), bottomY)
            shade.close()
        }
        lit.lineTo(w * xs[n - 1], bottomY)
        lit.close()
        return Dunes(lit, shade)
    }

    /** A long, slim cloud lit from underneath, the kind that stretches across a desert sunset. */
    private fun DrawScope.cloudStreak(x0: Float, x1: Float, y: Float, thick: Float, body: Color, edge: Color, dp: Float) {
        val xm = (x0 + x1) / 2f
        val p = Path().apply {
            moveTo(x0, y)
            quadraticBezierTo(xm, y - thick, x1, y)
            quadraticBezierTo(xm, y + thick * 0.30f, x0, y)
            close()
        }
        drawPath(p, body)
        // the sun-side underside catches the gold
        drawLine(edge, Offset(x0 + (x1 - x0) * 0.12f, y + thick * 0.06f), Offset(x1 - (x1 - x0) * 0.05f, y), 1.3f * dp, StrokeCap.Round)
    }

    /** A lone traveller with a staff, standing on a crest. [s] is the height. */
    private fun DrawScope.wanderer(base: Offset, s: Float, color: Color) {
        drawLine(color.copy(alpha = 0.30f), base, Offset(base.x - s * 2.4f, base.y + s * 0.05f), s * 0.07f, StrokeCap.Round)
        val cloak = Path().apply {
            moveTo(base.x - s * 0.16f, base.y)
            lineTo(base.x - s * 0.05f, base.y - s * 0.72f)
            lineTo(base.x + s * 0.07f, base.y - s * 0.72f)
            lineTo(base.x + s * 0.18f, base.y)
            close()
        }
        drawPath(cloak, color)
        drawCircle(color, s * 0.10f, Offset(base.x, base.y - s * 0.84f))
        drawLine(color, Offset(base.x + s * 0.26f, base.y + s * 0.02f), Offset(base.x + s * 0.22f, base.y - s * 1.0f), s * 0.035f, StrokeCap.Round)
    }

    /**
     * Canyon (the SANDS preset): golden hour in the high desert: an aubergine sky melting through rose and coral into gold, a huge sun sinking
     * behind razor-edged dunes (sunlit on one face, in shadow on the other), distant buttes and one lone wanderer.
     */
    private fun sands() = DayTheme(
        title = "Canyon", subtitle = "Mesas and razor dunes at golden hour",
        accent = Color(0xFFFF9E8A),
        scheme = darkColorScheme(
            primary = Color(0xFFFF9E8A), onPrimary = Color(0xFF3F1010),
            secondary = Color(0xFFFFC978), onSecondary = Color(0xFF3A2400),
            tertiary = Color(0xFFC9A6FF),
            background = Color(0xFF251530), surface = Color(0xFF1D1026), surfaceVariant = Color(0xFF3A2142),
            onBackground = Color(0xFFFFF1E8), onSurface = Color(0xFFFFF1E8), outline = Color(0xFF9A7A8A)
        ),
        sky = listOf(
            0.00f to Color(0xFF2A1740), 0.20f to Color(0xFF47204E), 0.38f to Color(0xFF7A2F5E), 0.52f to Color(0xFFB84A5E),
            0.62f to Color(0xFFE8765A), 0.70f to Color(0xFFFFB066), 0.76f to Color(0xFFFFD08A), 1.00f to Color(0xFF2A1226)
        ),
        glows = { w, h -> listOf(halo(sandsSun(w, h), w * 0.85f, Color(0xFFFF9A5C), 0.42f)) },
        scene = { animated ->
            val w = size.width; val h = size.height; val dp = density
            val stars = makeStars(w, h, dp, 61L, 30, 0.24f)
            val sun = sandsSun(w, h)
            val sunR = w * 0.07f
            val far = duneLayer(w, h, listOf(-0.10f, 0.18f, 0.42f, 0.66f, 0.90f, 1.15f), listOf(0.665f, 0.645f, 0.670f, 0.655f, 0.670f, 0.650f), 0.012f, 0.80f)
            val midXs = listOf(-0.10f, 0.30f, 0.58f, 0.85f, 1.15f)
            val midYs = listOf(0.745f, 0.715f, 0.745f, 0.720f, 0.740f)
            val mid = duneLayer(w, h, midXs, midYs, 0.020f, 0.88f)
            val near = duneLayer(w, h, listOf(-0.15f, 0.12f, 0.50f, 0.80f, 1.20f), listOf(0.830f, 0.795f, 0.835f, 0.800f, 0.840f), 0.030f, 0.96f)
            val front = duneLayer(w, h, listOf(-0.20f, 0.25f, 0.62f, 1.10f), listOf(0.925f, 0.890f, 0.930f, 0.910f), 0.035f, 1.0f)
            val buttes = Path().apply {
                moveTo(w * 0.02f, h * 0.675f)
                lineTo(w * 0.02f, h * 0.640f); lineTo(w * 0.07f, h * 0.636f); lineTo(w * 0.08f, h * 0.610f)
                lineTo(w * 0.13f, h * 0.608f); lineTo(w * 0.145f, h * 0.636f); lineTo(w * 0.22f, h * 0.640f)
                lineTo(w * 0.235f, h * 0.622f); lineTo(w * 0.29f, h * 0.621f); lineTo(w * 0.31f, h * 0.675f)
                close()
            }
            fun litBrush(top: Color, bottom: Color, y0: Float, y1: Float) = Brush.verticalGradient(listOf(top, bottom), h * y0, h * y1)
            fun shadeBrush(c: Color, y0: Float, y1: Float) =
                Brush.verticalGradient(listOf(c.copy(alpha = 0.92f), c.copy(alpha = 0.55f)), h * y0, h * y1)
            val farLit = litBrush(Color(0xFFE08A6E), Color(0xFF9C5260), 0.64f, 0.76f)
            val midLit = litBrush(Color(0xFFEFA25C), Color(0xFFA8573F), 0.71f, 0.86f)
            val nearLit = litBrush(Color(0xFFC7683F), Color(0xFF6A3040), 0.79f, 0.93f)
            val frontLit = litBrush(Color(0xFF6A3040), Color(0xFF2E1530), 0.89f, 1.0f)
            val crest = Offset(w * midXs[1], h * midYs[1])
            val draw: DrawScope.() -> Unit = {
                if (!animated) drawStars(stars, Color(0xFFFFE8F0))
                // lenticular cloud streaks, lit from below
                val rose = Color(0xFFFF9C98)
                val gold = Color(0xFFFFD08A)
                cloudStreak(w * 0.04f, w * 0.58f, h * 0.300f, h * 0.014f, rose.copy(alpha = 0.40f), gold.copy(alpha = 0.55f), dp)
                cloudStreak(w * 0.34f, w * 0.92f, h * 0.395f, h * 0.018f, rose.copy(alpha = 0.50f), gold.copy(alpha = 0.65f), dp)
                cloudStreak(w * -0.02f, w * 0.36f, h * 0.470f, h * 0.012f, rose.copy(alpha = 0.45f), gold.copy(alpha = 0.60f), dp)
                cloudStreak(w * 0.56f, w * 1.04f, h * 0.520f, h * 0.012f, Color(0xFFFFB08A).copy(alpha = 0.50f), gold.copy(alpha = 0.70f), dp)
                // the sun, in poster-like rings
                drawCircle(halo(sun, w * 0.55f, Color(0xFFFFB066), 0.55f), w * 0.55f, sun)
                drawCircle(Color(0xFFFFD9A0).copy(alpha = 0.22f), sunR * 2.0f, sun)
                drawCircle(Color(0xFFFFE6B0).copy(alpha = 0.38f), sunR * 1.4f, sun)
                drawCircle(Color(0xFFFFF3D2), sunR, sun)
                // distant buttes, hazed by the light
                drawPath(buttes, Color(0xFF8A3E5E).copy(alpha = 0.70f))
                drawPath(far.lit, farLit)
                drawPath(far.shade, shadeBrush(Color(0xFF6A2F58), 0.64f, 0.76f))
                mistBand(w, h * 0.64f, h * 0.74f, Color(0xFFFFB066), 0.30f)
                drawPath(mid.lit, midLit)
                drawPath(mid.shade, shadeBrush(Color(0xFF6E2F4A), 0.71f, 0.86f))
                wanderer(crest, h * 0.024f, Color(0xFF2A1226))
                mistBand(w, h * 0.77f, h * 0.88f, Color(0xFF3A1730), 0.28f)
                drawPath(near.lit, nearLit)
                drawPath(near.shade, shadeBrush(Color(0xFF3E1A34), 0.79f, 0.93f))
                drawPath(front.lit, frontLit)
                drawPath(front.shade, shadeBrush(Color(0xFF1E0E26), 0.89f, 1.0f))
            }
            draw
        }
    )

    // ---- Sands: one colossal dune, seen from its foot -------------------------------------------------------------

    /** The sun sinks at the left, just clear of the giant dune's flank. Shared with the animation. */
    internal fun towerSun(w: Float, h: Float): Offset = Offset(w * 0.20f, h * 0.585f)

    // The giant dune, as fractions of the screen. Its peak is near the top edge, so the eye has to climb.
    private val TOWER_PEAK = Offset(0.58f, 0.045f)
    private val TOWER_LEFT = listOf(
        TOWER_PEAK, Offset(0.50f, 0.15f), Offset(0.43f, 0.27f), Offset(0.36f, 0.40f), Offset(0.30f, 0.52f),
        Offset(0.26f, 0.62f), Offset(0.21f, 0.72f), Offset(0.05f, 0.80f), Offset(-0.06f, 0.86f)
    )
    private val TOWER_RIGHT = listOf(
        TOWER_PEAK, Offset(0.66f, 0.075f), Offset(0.75f, 0.12f), Offset(0.86f, 0.17f), Offset(0.96f, 0.20f), Offset(1.06f, 0.235f)
    )
    /** The knife-edge ridge that splits the lit face (left) from the shadow face (right), peak to foot. */
    private val TOWER_RIDGE = listOf(
        TOWER_PEAK, Offset(0.60f, 0.20f), Offset(0.57f, 0.36f), Offset(0.60f, 0.52f), Offset(0.55f, 0.66f),
        Offset(0.60f, 0.80f), Offset(0.56f, 0.92f), Offset(0.58f, 1.02f)
    )

    /** x (as a fraction of the width) of a polyline at height [y] (a fraction of the height); clamps at the ends. */
    private fun xAtY(pts: List<Offset>, y: Float): Float {
        if (y <= pts.first().y) return pts.first().x
        for (i in 0 until pts.size - 1) {
            val a = pts[i]; val b = pts[i + 1]
            if (y <= b.y) return a.x + (b.x - a.x) * ((y - a.y) / (b.y - a.y))
        }
        return pts.last().x
    }

    /** Continues the path, which must already be at pts[0], through the points as one smooth curve. */
    private fun Path.smoothThrough(pts: List<Offset>, w: Float, h: Float) {
        for (i in 1 until pts.size - 1) {
            val c = pts[i]; val n = pts[i + 1]
            quadraticBezierTo(c.x * w, c.y * h, (c.x + n.x) / 2f * w, (c.y + n.y) / 2f * h)
        }
        lineTo(pts.last().x * w, pts.last().y * h)
    }

    /**
     * Sands: standing at the foot of a dune so large that the peak is up by the top of the screen. The last light
     * catches its left face and the knife-edge ridge; its other face is already night. The sun is going down beside
     * it, a few tiny climbers show the scale, and the wind tears a plume of sand off the crest.
     */
    private fun toweringSands() = DayTheme(
        title = "Sands", subtitle = "A dune towering into the dusk",
        accent = Color(0xFFFFB347),
        scheme = darkColorScheme(
            primary = Color(0xFFFFB347), onPrimary = Color(0xFF3A2200),
            secondary = Color(0xFFFF8A5B), onSecondary = Color(0xFF3F1500),
            tertiary = Color(0xFF7FD3D0),
            background = Color(0xFF12202C), surface = Color(0xFF0D1822), surfaceVariant = Color(0xFF22394A),
            onBackground = Color(0xFFFFF3E2), onSurface = Color(0xFFFFF3E2), outline = Color(0xFF7C8E9A)
        ),
        sky = listOf(
            0.00f to Color(0xFF0B1E33), 0.22f to Color(0xFF1A3B5C), 0.42f to Color(0xFF5C4A6B), 0.56f to Color(0xFFC8603A),
            0.64f to Color(0xFFFFA23A), 0.70f to Color(0xFFFFC76A), 1.00f to Color(0xFF1A1018)
        ),
        glows = { w, h ->
            listOf(
                halo(towerSun(w, h), w * 0.90f, Color(0xFFFF9A3C), 0.45f),
                halo(Offset(w * TOWER_PEAK.x, h * TOWER_PEAK.y), w * 0.45f, Color(0xFFFFB35A), 0.16f)
            )
        },
        scene = { animated ->
            val w = size.width; val h = size.height; val dp = density
            val stars = makeStars(w, h, dp, 83L, 36, 0.30f)
            val sun = towerSun(w, h)
            val sunR = w * 0.075f

            // distant, sun-hazed dunes on the left, and the nearer foothill that the sun is sinking behind
            val farHaze = Path().apply {
                moveTo(-0.1f * w, h * 0.60f)
                lineTo(-0.1f * w, h * 0.585f); quadraticBezierTo(w * 0.10f, h * 0.570f, w * 0.30f, h * 0.595f)
                lineTo(w * 0.40f, h * 0.60f); lineTo(w * 0.40f, h * 1.02f); lineTo(-0.1f * w, h * 1.02f); close()
            }
            val foothill = Path().apply {
                moveTo(-0.1f * w, h * 1.02f)
                lineTo(-0.1f * w, h * 0.625f)
                quadraticBezierTo(w * 0.06f, h * 0.598f, w * 0.20f, h * 0.592f)
                quadraticBezierTo(w * 0.34f, h * 0.590f, w * 0.44f, h * 0.640f)
                lineTo(w * 0.44f, h * 1.02f); close()
            }

            // the giant dune: whole body, then its two faces
            val body = Path().apply {
                moveTo(-0.06f * w, h * 1.02f)
                lineTo(TOWER_LEFT.last().x * w, TOWER_LEFT.last().y * h)
                smoothThrough(TOWER_LEFT.reversed(), w, h)
                smoothThrough(TOWER_RIGHT, w, h)
                lineTo(1.06f * w, h * 1.02f); close()
            }
            val litFace = Path().apply {
                moveTo(-0.06f * w, h * 1.02f)
                lineTo(TOWER_LEFT.last().x * w, TOWER_LEFT.last().y * h)
                smoothThrough(TOWER_LEFT.reversed(), w, h)
                smoothThrough(TOWER_RIDGE, w, h)
                close()
            }
            val shadeFace = Path().apply {
                moveTo(TOWER_PEAK.x * w, TOWER_PEAK.y * h)
                smoothThrough(TOWER_RIGHT, w, h)
                lineTo(1.06f * w, h * 1.02f)
                lineTo(TOWER_RIDGE.last().x * w, TOWER_RIDGE.last().y * h)
                smoothThrough(TOWER_RIDGE.reversed(), w, h)
                close()
            }
            val crestLine = Path().apply {
                moveTo(TOWER_LEFT.last().x * w, TOWER_LEFT.last().y * h)
                smoothThrough(TOWER_LEFT.reversed(), w, h)
            }
            val ridgeLine = Path().apply {
                moveTo(TOWER_PEAK.x * w, TOWER_PEAK.y * h)
                smoothThrough(TOWER_RIDGE, w, h)
            }
            // soft planes across the shadow face, so the night side is not one flat mass
            val planeA = Path().apply {
                moveTo(0.60f * w, 0.30f * h); lineTo(1.06f * w, 0.50f * h); lineTo(1.06f * w, 0.68f * h); lineTo(0.57f * w, 0.50f * h); close()
            }
            val planeB = Path().apply {
                moveTo(0.60f * w, 0.62f * h); lineTo(1.06f * w, 0.78f * h); lineTo(1.06f * w, 0.94f * h); lineTo(0.58f * w, 0.88f * h); close()
            }
            val rightCrest = Path().apply {
                moveTo(TOWER_PEAK.x * w, TOWER_PEAK.y * h)
                smoothThrough(TOWER_RIGHT, w, h)
            }
            val litBrush = Brush.verticalGradient(listOf(Color(0xFFFFB35A), Color(0xFFE0773F), Color(0xFF8A3F3A), Color(0xFF4A2433)), h * 0.04f, h * 1.0f)
            val shadeBrush = Brush.verticalGradient(listOf(Color(0xFF3B2347), Color(0xFF1E1530), Color(0xFF110B1B)), h * 0.04f, h * 1.0f)
            val farBrush = Brush.verticalGradient(listOf(Color(0xFFE07A4A), Color(0xFF8A4A52)), h * 0.57f, h * 0.70f)
            val footBrush = Brush.verticalGradient(listOf(Color(0xFFB5583A), Color(0xFF4A2A3A)), h * 0.59f, h * 0.80f)

            val draw: DrawScope.() -> Unit = {
                if (!animated) drawStars(stars, Color(0xFFE6F2FF))
                // a faint column of light above the setting sun, and the sun itself
                drawRect(
                    Brush.verticalGradient(listOf(Color.Transparent, Color(0xFFFFC06A).copy(alpha = 0.28f)), sun.y - h * 0.22f, sun.y),
                    Offset(sun.x - sunR * 0.28f, sun.y - h * 0.22f), Size(sunR * 0.56f, h * 0.22f)
                )
                drawCircle(halo(sun, sunR * 3.2f, Color(0xFFFFB066), 0.55f), sunR * 3.2f, sun)
                drawCircle(Color(0xFFFFE6B0).copy(alpha = 0.40f), sunR * 1.45f, sun)
                drawCircle(Color(0xFFFFF3D2), sunR, sun)
                drawPath(farHaze, farBrush)
                drawPath(foothill, footBrush)
                mistBand(w, h * 0.60f, h * 0.70f, Color(0xFFFFA23A), 0.28f)

                // the giant dune
                drawPath(body, Color(0xFF2A1A3A))
                drawPath(litFace, litBrush)
                drawPath(shadeFace, shadeBrush)

                drawPath(planeA, Color(0xFF5A3A70).copy(alpha = 0.26f))
                drawPath(planeB, Color(0xFF5A3A70).copy(alpha = 0.18f))
                // a cool rim from the evening sky along the far crest
                drawPath(rightCrest, Color(0xFF6FA8C8).copy(alpha = 0.45f), style = Stroke(width = 1.4f * dp, cap = StrokeCap.Round))

                // wind ripples across the lit face
                val ripple = Color(0xFF7A2F2A).copy(alpha = 0.24f)
                for (k in 0 until 15) {
                    val fy = 0.13f + 0.055f * k
                    val x0 = (xAtY(TOWER_LEFT, fy) + 0.03f + (k % 3) * 0.02f) * w
                    val x1 = (xAtY(TOWER_RIDGE, fy) - 0.05f - (k % 2) * 0.02f) * w
                    if (x1 - x0 < w * 0.06f) continue
                    val rp = Path().apply {
                        moveTo(x0, fy * h)
                        quadraticBezierTo((x0 + x1) / 2f, fy * h - h * 0.012f, x1, fy * h + h * 0.004f)
                    }
                    drawPath(rp, ripple, style = Stroke(width = 1.1f * dp, cap = StrokeCap.Round))
                }

                // the last light on the crest and along the ridge
                drawPath(crestLine, Color(0xFFFFD99A).copy(alpha = 0.18f), style = Stroke(width = 7f * dp, cap = StrokeCap.Round))
                drawPath(crestLine, Color(0xFFFFE2A8).copy(alpha = 0.75f), style = Stroke(width = 1.6f * dp, cap = StrokeCap.Round))
                drawPath(ridgeLine, Color(0xFFFFC77A).copy(alpha = 0.16f), style = Stroke(width = 6f * dp, cap = StrokeCap.Round))
                drawPath(ridgeLine, Color(0xFFFFD08A).copy(alpha = 0.60f), style = Stroke(width = 1.2f * dp, cap = StrokeCap.Round))

                // sand torn off the peak by the wind
                val px = TOWER_PEAK.x * w; val py = TOWER_PEAK.y * h
                for (i in 0 until 5) {
                    val len = w * (0.34f - 0.045f * i)
                    val plume = Path().apply {
                        moveTo(px, py + i * 1.5f * dp)
                        quadraticBezierTo(px + len * 0.5f, py - h * 0.008f + i * 3f * dp, px + len, py + h * (0.010f + 0.004f * i))
                    }
                    drawPath(plume, Color(0xFFFFD99A).copy(alpha = 0.38f - 0.06f * i), style = Stroke(width = (3.4f - 0.5f * i) * dp, cap = StrokeCap.Round))
                }

                // climbers on the ridge: tiny, so the dune is huge
                val ink = Color(0xFF1A0E1A)
                for (i in 0 until 4) {
                    val fy = 0.50f + 0.028f * i
                    val bx = (xAtY(TOWER_RIDGE, fy) - 0.010f - 0.002f * i) * w
                    val by = fy * h
                    val hh = h * 0.0125f
                    drawLine(ink, Offset(bx, by), Offset(bx + hh * 0.12f, by - hh * 0.8f), hh * 0.22f, StrokeCap.Round)
                    drawCircle(ink, hh * 0.15f, Offset(bx + hh * 0.14f, by - hh * 0.98f))
                    if (i < 3) drawLine(ink.copy(alpha = 0.45f), Offset(bx, by - hh * 0.5f), Offset(bx - 0.0f * w, by - h * 0.028f + hh * 0.5f), 0.6f * dp)
                }

                // keep the bottom controls readable
                drawRect(
                    Brush.verticalGradient(listOf(Color.Transparent, Color(0xFF0A0610).copy(alpha = 0.55f)), h * 0.82f, h),
                    Offset(0f, h * 0.82f), Size(w, h * 0.18f)
                )
            }
            draw
        }
    )

    /** Alaska in winter: igloos on blue snow under a cold dusk sky, a warm light in the doorway. */
    private fun winter() = DayTheme(
        title = "Winter", subtitle = "Igloos under a cold sky",
        accent = Color(0xFFFFCF85),
        scheme = darkColorScheme(
            primary = Color(0xFFFFCF85), onPrimary = Color(0xFF3A2600),
            secondary = Color(0xFFA8EBFF), onSecondary = Color(0xFF00303D),
            tertiary = Color(0xFFD9C6FF),
            background = Color(0xFF183672), surface = Color(0xFF0F2652), surfaceVariant = Color(0xFF274E8C),
            onBackground = Color.White, onSurface = Color.White, outline = Color(0xFF8FB0E0)
        ),
        sky = listOf(
            0.00f to Color(0xFF0B1D3F), 0.38f to Color(0xFF183672), 0.58f to Color(0xFF274E8C), 0.66f to Color(0xFF356094),
            0.74f to Color(0xFF5A82BA), 0.80f to Color(0xFFB6CBE4), 0.85f to Color(0xFFDCD8E8), 1.00f to Color(0xFF1B2E55)
        ),
        glows = { w, h -> listOf(halo(Offset(w * 0.70f, h * 0.84f), w * 0.40f, Color(0xFFFFD6C0), 0.30f)) },
        scene = { animated ->
            val w = size.width; val h = size.height; val dp = density
            val stars = makeStars(w, h, dp, 63L, 50, 0.34f)
            val peaksFar = ridgePath(w, h, h * 0.845f, h * 0.075f, 1.5f, 0.5f, true, 71L)
            val peaksMid = ridgePath(w, h, h * 0.865f, h * 0.050f, 1.2f, 2.2f, true, 73L)
            val snow1 = ridgePath(w, h, h * 0.870f, h * 0.014f, 1.1f, 1.0f, false)
            val snow2 = ridgePath(w, h, h * 0.905f, h * 0.016f, 0.9f, 3.0f, false)
            val snow3 = ridgePath(w, h, h * 0.945f, h * 0.018f, 0.8f, 4.6f, false)
            val snow4 = ridgePath(w, h, h * 0.985f, h * 0.012f, 0.7f, 0.4f, false)
            val draw: DrawScope.() -> Unit = {
                if (!animated) drawStars(stars, Color(0xFFE8F0FF))
                drawPath(peaksFar, Color(0xFF7F9CC6).copy(alpha = 0.90f))
                drawPath(peaksMid, Color(0xFF9DB6D8).copy(alpha = 0.95f))
                mistBand(w, h * 0.82f, h * 0.89f, Color(0xFFFFE0D0), 0.25f)
                drawPath(snow1, Color(0xFFD9E4F2))
                // far firs on the first snow field, then the small far igloos
                for (i in 0 until 7) snowPine(w * (0.04f + i * 0.045f), h * 0.884f, h * (0.034f + (i % 3) * 0.006f))
                for (i in 0 until 5) snowPine(w * (0.80f + i * 0.05f), h * 0.884f, h * (0.030f + (i % 2) * 0.008f))
                igloo(w * 0.50f, h * 0.884f, w * 0.050f, false)
                igloo(w * 0.70f, h * 0.888f, w * 0.040f, true)
                drawPath(snow2, Color(0xFFC2D3EA))
                igloo(w * 0.78f, h * 0.918f, w * 0.085f, true)
                igloo(w * 0.40f, h * 0.915f, w * 0.060f, false)
                drawPath(snow3, Color(0xFFA6BCDD))
                // the main igloo, front and centre-left
                igloo(w * 0.24f, h * 0.962f, w * 0.150f, true)
                // a trail of footprints leading to it
                for (i in 0 until 9) {
                    val t = i / 9f
                    drawOval(Color(0xFF7F98BE).copy(alpha = 0.45f), Offset(w * (0.62f - t * 0.30f), h * (0.972f - t * 0.004f)), Size(5f * dp, 2.6f * dp))
                }
                snowPine(w * 0.94f, h * 0.975f, h * 0.075f)
                snowPine(w * 0.03f, h * 0.985f, h * 0.060f)
                drawPath(snow4, Color(0xFF6F8DBB))
            }
            draw
        }
    )

    /** The northern lights over a frozen lake in Alaska, with a lone cabin and a black spruce forest. */
    private fun aurora() = DayTheme(
        title = "Aurora", subtitle = "Northern lights",
        accent = Color(0xFF7CF0C0),
        scheme = darkColorScheme(
            primary = Color(0xFF7CF0C0), onPrimary = Color(0xFF00301F),
            secondary = Color(0xFFDCCFFF), onSecondary = Color(0xFF1C0E40),
            tertiary = Color(0xFF8FE3F0),
            background = Color(0xFF06182B), surface = Color(0xFF0B1F33), surfaceVariant = Color(0xFF142E45),
            onBackground = Color(0xFFEAFFF6), onSurface = Color(0xFFEAFFF6), outline = Color(0xFF3D6A78)
        ),
        sky = listOf(
            0.00f to Color(0xFF020812), 0.40f to Color(0xFF06182B), 0.68f to Color(0xFF0B2A3A),
            0.82f to Color(0xFF12404A), 1.00f to Color(0xFF03090F)
        ),
        glows = { w, h ->
            listOf(
                halo(Offset(w * 0.35f, h * 0.30f), w * 0.55f, Color(0xFF2BE59A), 0.20f),
                halo(Offset(w * 0.75f, h * 0.22f), w * 0.45f, Color(0xFF8A5CFF), 0.18f)
            )
        },
        scene = { animated ->
            val w = size.width; val h = size.height; val dp = density
            val stars = makeStars(w, h, dp, 4242L, 130, 0.70f)
            val mountains = ridgePath(w, h, h * 0.835f, h * 0.060f, 1.4f, 0.8f, true, 91L)
            val shore = ridgePath(w, h, h * 0.870f, h * 0.012f, 1.0f, 2.0f, false)
            val trees = pineRow(w, h, h * 0.915f, h * 0.070f, 17L)
            val far = pineRow(w, h, h * 0.885f, h * 0.045f, 19L)
            val bank = ridgePath(w, h, h * 0.975f, h * 0.014f, 0.7f, 1.4f, false)
            val draw: DrawScope.() -> Unit = {
                if (!animated) {
                    drawStars(stars, Color(0xFFE8FFF6))
                    drawAurora(w, h, dp, 0f)
                }
                drawPath(mountains, Color(0xFF0A2230))
                drawPath(shore, Color(0xFF0E2A38))
                // the frozen lake takes a faint copy of the lights
                drawRect(
                    Brush.verticalGradient(listOf(Color(0xFF2BE59A).copy(alpha = 0.14f), Color.Transparent), h * 0.875f, h * 0.935f),
                    Offset(0f, h * 0.875f), Size(w, h * 0.06f)
                )
                drawOval(Color(0xFF8A5CFF).copy(alpha = 0.10f), Offset(w * 0.55f, h * 0.885f), Size(w * 0.40f, h * 0.018f))
                drawPath(far, Color(0xFF07161F))
                drawPath(trees, Color(0xFF04121A))
                // the cabin among the trees
                run {
                    val cx = w * 0.70f
                    val by = h * 0.915f
                    val bw = w * 0.060f
                    val bh = bw * 0.55f
                    drawRect(Color(0xFF05101A), Offset(cx - bw / 2f, by - bh), Size(bw, bh))
                    drawPath(Path().apply {
                        moveTo(cx - bw * 0.62f, by - bh); lineTo(cx, by - bh - bh * 0.75f); lineTo(cx + bw * 0.62f, by - bh); close()
                    }, Color(0xFF05101A))
                    drawRect(Color(0xFF05101A), Offset(cx + bw * 0.18f, by - bh - bh * 0.80f), Size(bw * 0.10f, bh * 0.45f))
                    val win = Offset(cx - bw * 0.30f, by - bh * 0.72f)
                    drawCircle(Brush.radialGradient(listOf(Color(0xFFFFC46B).copy(alpha = 0.45f), Color.Transparent), Offset(win.x + bw * 0.1f, win.y + bh * 0.15f), bw * 0.5f), bw * 0.5f, Offset(win.x + bw * 0.1f, win.y + bh * 0.15f))
                    drawRect(Color(0xFFFFC46B), win, Size(bw * 0.20f, bh * 0.32f))
                }
                drawPath(bank, Color(0xFF03090F))
            }
            draw
        }
    )

    /**
     * Night meadow: tall grass in the foreground with fireflies glowing between the blades, a lake on the right and a
     * small arched bridge far away in the haze. No moon: the light comes from the fireflies and a faint glow on the water.
     */
    private fun fireflies() = DayTheme(
        title = "Fireflies", subtitle = "Tall grass, a distant bridge and a lake",
        accent = Color(0xFFE6F76B),
        scheme = darkColorScheme(
            primary = Color(0xFFE6F76B), onPrimary = Color(0xFF2A3000),
            secondary = Color(0xFF9FE3C8), onSecondary = Color(0xFF00302A),
            tertiary = Color(0xFFFFD98A),
            background = Color(0xFF07131F), surface = Color(0xFF0C1C2A), surfaceVariant = Color(0xFF16303A),
            onBackground = Color(0xFFEFFAE8), onSurface = Color(0xFFEFFAE8), outline = Color(0xFF47705F)
        ),
        sky = listOf(
            0.00f to Color(0xFF030913), 0.40f to Color(0xFF07131F), 0.68f to Color(0xFF0C2230),
            0.82f to Color(0xFF123229), 1.00f to Color(0xFF020807)
        ),
        glows = { w, h ->
            listOf(
                halo(Offset(w * 0.78f, h * 0.88f), w * 0.55f, Color(0xFF7FD6C0), 0.10f),
                halo(Offset(w * 0.30f, h * 0.92f), w * 0.60f, Color(0xFFD7F24A), 0.10f)
            )
        },
        scene = { animated ->
            val w = size.width; val h = size.height; val dp = density
            val stars = makeStars(w, h, dp, 5151L, 80, 0.55f)
            val hills = ridgePath(w, h, h * 0.800f, h * 0.040f, 1.2f, 0.6f, false)
            val farTrees = pineRow(w, h, h * 0.835f, h * 0.045f, 23L)
            // the lake fills the right side: its far shore is a gentle line, its near shore curves in from the left
            val lakeTop = h * 0.835f
            val lake = Path().apply {
                moveTo(w * 0.40f, lakeTop)
                lineTo(w, lakeTop)
                lineTo(w, h * 1.0f)
                cubicTo(w * 0.70f, h * 0.985f, w * 0.52f, h * 0.955f, w * 0.40f, h * 0.915f)
                cubicTo(w * 0.36f, h * 0.885f, w * 0.34f, h * 0.855f, w * 0.40f, lakeTop)
                close()
            }
            val flies = run {
                val rnd = Random(808L)
                List(28) { Offset(w * (0.03f + rnd.nextFloat() * 0.94f), h * (0.74f + rnd.nextFloat() * 0.22f)) }
            }
            // blades of tall grass: a back row (dim, shorter) and a front row (dark, taller), denser on the left
            class Blade(val x: Float, val len: Float, val lean: Float, val wd: Float)
            fun blades(n: Int, seed: Long, minLen: Float, maxLen: Float, xMax: Float): List<Blade> {
                val rnd = Random(seed)
                return List(n) {
                    val x = w * xMax * rnd.nextFloat().pow(0.8f)
                    Blade(x, h * (minLen + rnd.nextFloat() * (maxLen - minLen)), (rnd.nextFloat() - 0.5f) * w * 0.07f, (1.4f + rnd.nextFloat() * 1.8f) * dp)
                }
            }
            fun grass(list: List<Blade>): Path = Path().apply {
                val base = h * 1.0f
                for (b in list) {
                    moveTo(b.x - b.wd, base)
                    quadraticBezierTo(b.x + b.lean * 0.2f, base - b.len * 0.55f, b.x + b.lean, base - b.len)
                    quadraticBezierTo(b.x + b.lean * 0.3f + b.wd, base - b.len * 0.5f, b.x + b.wd, base)
                    close()
                }
            }
            // one path per row, built once, instead of ~290 paths allocated each time the scene is drawn
            val backGrass = grass(blades(170, 61L, 0.050f, 0.115f, 1.0f))
            val frontGrass = grass(blades(120, 62L, 0.085f, 0.190f, 0.70f))
            val bridgeY = h * 0.812f
            val draw: DrawScope.() -> Unit = {
                if (!animated) drawStars(stars, Color(0xFFEAF6FF))
                drawPath(hills, Color(0xFF0B1E2B))
                drawPath(farTrees, Color(0xFF071620))
                // the lake, with a faint pale glow of the night sky lying on it
                drawPath(lake, Brush.verticalGradient(listOf(Color(0xFF123342), Color(0xFF071820)), lakeTop, h))
                for (i in 0 until 7) {
                    val ww = w * (0.20f - i * 0.02f)
                    drawRoundRect(
                        Color(0xFFB9E4D6).copy(alpha = 0.16f - i * 0.018f),
                        Offset(w * 0.72f - ww / 2f, h * (0.865f + i * 0.016f)), Size(ww, 1.6f * dp), CornerRadius(dp, dp)
                    )
                }
                // a small arched bridge far away, hazy, standing in the lake
                val bx0 = w * 0.40f; val bx1 = w * 0.96f
                val bc = Color(0xFF16313A)
                drawRect(bc, Offset(bx0, bridgeY), Size(bx1 - bx0, 2.2f * dp))
                val spans = 4
                val sw = (bx1 - bx0) / spans
                for (i in 0 until spans) {
                    val x0 = bx0 + sw * i
                    val arch = Path().apply {
                        moveTo(x0, bridgeY + 2.2f * dp)
                        quadraticBezierTo(x0 + sw / 2f, bridgeY + sw * 0.55f, x0 + sw, bridgeY + 2.2f * dp)
                        lineTo(x0 + sw, bridgeY + 2.2f * dp + 3f * dp)
                        quadraticBezierTo(x0 + sw / 2f, bridgeY + sw * 0.55f + 3f * dp, x0, bridgeY + 2.2f * dp + 3f * dp)
                        close()
                    }
                    drawPath(arch, bc)
                    drawRect(bc, Offset(x0 - 1.5f * dp, bridgeY), Size(3f * dp, (lakeTop - bridgeY) + h * 0.012f))
                    // a tiny lamp on the parapet and its reflection
                    val lp = Offset(x0 + sw / 2f, bridgeY - 3f * dp)
                    drawCircle(halo(lp, 10f * dp, Color(0xFFFFE9A8), 0.55f), 10f * dp, lp)
                    drawCircle(Color(0xFFFFF3C4), 1.3f * dp, lp)
                }
                drawRect(bc, Offset(bx1 - 1.5f * dp, bridgeY), Size(3f * dp, (lakeTop - bridgeY) + h * 0.012f))
                mistBand(w, h * 0.82f, h * 0.88f, Color(0xFF9FD8C0), 0.12f)
                // tall grass, back row then front row
                drawPath(backGrass, Color(0xFF0A241F))
                // still picture of the fireflies (SceneryMotion makes them move when Animate is on)
                if (!animated) {
                    for ((i, p) in flies.withIndex()) {
                        val r = (2.0f + (i % 3) * 0.7f) * dp
                        drawCircle(halo(p, r * 5f, Color(0xFFE6F76B), 0.40f), r * 5f, p)
                        drawCircle(Color(0xFFF6FFB0), r * 0.6f, p)
                    }
                }
                drawPath(frontGrass, Color(0xFF030D0B))
            }
            draw
        }
    )

    // ── Farmhouse: an original country-morning scene (all shapes drawn here, nothing borrowed) ──

    internal fun farmerBase(w: Float, h: Float) = Offset(w * 0.30f, h * 0.978f)
    internal fun farmerHeight(h: Float) = h * 0.052f
    internal fun chairBase(w: Float, h: Float) = Offset(w * 0.11f, h * 0.982f)
    internal fun chairHeight(h: Float) = h * 0.046f

    /** The farmer's arm and broom; [swing] (in farmer-heights) sweeps the broom to and fro. */
    internal fun DrawScope.drawFarmerBroom(w: Float, h: Float, swing: Float) {
        val dp = density
        val b = farmerBase(w, h); val fh = farmerHeight(h)
        val shoulder = Offset(b.x + fh * 0.10f, b.y - fh * 0.72f)
        val hand = Offset(b.x + fh * 0.42f + swing * fh * 0.15f, b.y - fh * 0.42f)
        val tip = Offset(b.x + fh * 0.62f + swing * fh * 0.55f, b.y)
        drawLine(Color(0xFF7B3434), shoulder, hand, 2.4f * dp, StrokeCap.Round)          // sleeve
        drawLine(Color(0xFF7A5A36), Offset(hand.x - (tip.x - hand.x) * 0.25f, hand.y - (b.y - hand.y) * 0.25f), tip, 1.5f * dp, StrokeCap.Round)
        val bristles = Path().apply {
            moveTo(tip.x - fh * 0.05f, tip.y - fh * 0.14f); lineTo(tip.x + fh * 0.05f, tip.y - fh * 0.14f)
            lineTo(tip.x + fh * 0.12f, tip.y); lineTo(tip.x - fh * 0.12f, tip.y); close()
        }
        drawPath(bristles, Color(0xFFC9A64A))
        drawCircle(Color(0xFFE0B08A), 1.3f * dp, hand)                                    // hand
    }

    /** A side-view rocking chair that tips by [deg] degrees on its curved runners. */
    internal fun DrawScope.drawRockingChair(w: Float, h: Float, deg: Float) {
        val dp = density
        val b = chairBase(w, h); val s = chairHeight(h)
        val wood = Color(0xFF4E3524)
        rotate(deg, pivot = Offset(b.x, b.y - s * 0.05f)) {
            val runner = Path().apply {
                moveTo(b.x - s * 0.44f, b.y - s * 0.07f)
                quadraticBezierTo(b.x, b.y + s * 0.07f, b.x + s * 0.44f, b.y - s * 0.07f)
            }
            drawPath(runner, wood, style = Stroke(width = 1.8f * dp, cap = StrokeCap.Round))
            fun ln(x0: Float, y0: Float, x1: Float, y1: Float, wd: Float) =
                drawLine(wood, Offset(b.x + x0 * s, b.y + y0 * s), Offset(b.x + x1 * s, b.y + y1 * s), wd * dp, StrokeCap.Round)
            ln(-0.26f, -0.07f, -0.24f, -0.30f, 1.6f)   // legs
            ln(0.26f, -0.07f, 0.24f, -0.29f, 1.6f)
            ln(-0.30f, -0.30f, 0.30f, -0.28f, 2.6f)    // seat
            ln(-0.28f, -0.30f, -0.36f, -1.00f, 1.8f)   // back posts
            ln(-0.20f, -0.30f, -0.28f, -1.00f, 1.8f)
            for (i in 0..3) {                         // slats
                val y = -0.50f - i * 0.15f
                ln(-0.285f - (i * 0.015f), y, -0.22f - (i * 0.012f), y, 1.4f)
            }
            ln(-0.17f, -0.55f, 0.22f, -0.52f, 1.6f)    // arm
            ln(0.22f, -0.52f, 0.24f, -0.29f, 1.4f)
        }
    }

    private fun farmhouse() = DayTheme(
        title = "Farmhouse", subtitle = "A quiet morning on a country road",
        accent = Color(0xFFFFC27A),
        scheme = darkColorScheme(
            primary = Color(0xFFFFC27A), onPrimary = Color(0xFF3A2200),
            secondary = Color(0xFFB7D58A), onSecondary = Color(0xFF1E3000),
            tertiary = Color(0xFFF2A58E),
            background = Color(0xFF1B2F46), surface = Color(0xFF223A55), surfaceVariant = Color(0xFF2E4A66),
            onBackground = Color(0xFFFFF6E8), onSurface = Color(0xFFFFF6E8), outline = Color(0xFF7C95A8)
        ),
        sky = listOf(
            0.00f to Color(0xFF244A74), 0.38f to Color(0xFF4B7DA6), 0.62f to Color(0xFFA9B9B4),
            0.74f to Color(0xFFF1C998), 0.82f to Color(0xFFF7DDB0), 1.00f to Color(0xFF2B3B22)
        ),
        glows = { w, h ->
            listOf(
                halo(Offset(w * 0.70f, h * 0.775f), w * 0.60f, Color(0xFFFFD79A), 0.34f),
                halo(Offset(w * 0.20f, h * 0.30f), w * 0.60f, Color(0xFFBFD9F2), 0.10f)
            )
        },
        scene = { animated ->
            val w = size.width; val h = size.height; val dp = density
            val sun = Offset(w * 0.70f, h * 0.775f)
            val farHills = ridgePath(w, h, h * 0.800f, h * 0.030f, 1.1f, 0.4f, false)
            val midHills = ridgePath(w, h, h * 0.822f, h * 0.022f, 1.6f, 2.0f, false)
            val field = ridgePath(w, h, h * 0.858f, h * 0.010f, 1.0f, 1.2f, false)
            val draw: DrawScope.() -> Unit = {
                // low morning sun and a few thin clouds
                drawCircle(halo(sun, w * 0.16f, Color(0xFFFFE7B0), 0.55f), w * 0.16f, sun)
                drawCircle(Color(0xFFFFF4D6), w * 0.040f, sun)
                if (!animated) {
                    discCloud(Offset(w * 0.22f, h * 0.60f), w * 0.11f, Color(0xFFFFEBD2).copy(alpha = 0.55f))
                    discCloud(Offset(w * 0.74f, h * 0.67f), w * 0.09f, Color(0xFFFFEBD2).copy(alpha = 0.50f))
                }
                drawPath(farHills, Color(0xFF8FA58E).copy(alpha = 0.85f))
                drawPath(midHills, Color(0xFF6F8E5E))
                // trees along the far hedgerow
                for (i in 0 until 7) {
                    roundTree(Offset(w * (0.05f + i * 0.145f), h * 0.846f), h * (0.030f + (i % 3) * 0.006f))
                }
                // the farm across the road: golden field, a red barn, hay stacks and a fence
                drawPath(field, Color(0xFFA9A14A))
                drawRect(Color(0xFF9C9540).copy(alpha = 0.7f), Offset(0f, h * 0.872f), Size(w, h * 0.04f))
                val bx = w * 0.60f; val by = h * 0.878f; val bw = w * 0.20f; val bh = h * 0.036f
                drawRect(Color(0xFF8A3B2C), Offset(bx, by - bh), Size(bw, bh))
                val roof = Path().apply {
                    moveTo(bx - bw * 0.05f, by - bh); lineTo(bx + bw * 0.5f, by - bh - bh * 0.62f); lineTo(bx + bw * 1.05f, by - bh); close()
                }
                drawPath(roof, Color(0xFF4A2F27))
                drawRect(Color(0xFF5E241B), Offset(bx + bw * 0.38f, by - bh * 0.62f), Size(bw * 0.24f, bh * 0.62f))
                drawLine(Color(0xFFE8D6B8), Offset(bx + bw * 0.38f, by - bh * 0.62f), Offset(bx + bw * 0.62f, by), 1f * dp)
                drawLine(Color(0xFFE8D6B8), Offset(bx + bw * 0.62f, by - bh * 0.62f), Offset(bx + bw * 0.38f, by), 1f * dp)
                // hay stacks near the road, ready to be collected
                for ((i, sx) in listOf(0.14f, 0.27f, 0.40f).withIndex()) {
                    val cx = w * sx; val cy = h * (0.905f - (i % 2) * 0.004f); val r = w * (0.042f - (i % 2) * 0.004f)
                    drawOval(Color(0x33000000), Offset(cx - r * 1.1f, cy - r * 0.10f), Size(r * 2.2f, r * 0.34f))
                    val stack = Path().apply {
                        moveTo(cx - r, cy)
                        cubicTo(cx - r, cy - r * 0.9f, cx - r * 0.35f, cy - r * 1.35f, cx, cy - r * 1.45f)
                        cubicTo(cx + r * 0.35f, cy - r * 1.35f, cx + r, cy - r * 0.9f, cx + r, cy)
                        close()
                    }
                    drawPath(stack, Color(0xFFD9A441))
                    drawPath(Path().apply {
                        moveTo(cx + r * 0.15f, cy - r * 1.40f)
                        cubicTo(cx + r * 0.55f, cy - r * 1.25f, cx + r, cy - r * 0.9f, cx + r, cy)
                        lineTo(cx + r * 0.35f, cy); close()
                    }, Color(0xFFB98530))
                    for (k in 1..3) drawLine(Color(0xFFB98530), Offset(cx - r * (0.8f - k * 0.1f), cy - r * 0.28f * k), Offset(cx + r * (0.5f - k * 0.1f), cy - r * 0.26f * k - r * 0.04f), 1f * dp)
                }
                // fence along the road
                var fx = 0f
                while (fx < w) { drawRect(Color(0xFF5A4636), Offset(fx, h * 0.896f), Size(1.6f * dp, h * 0.016f)); fx += w * 0.045f }
                drawRect(Color(0xFF5A4636), Offset(0f, h * 0.900f), Size(w, 1.2f * dp))
                // the road
                drawRect(Color(0xFF7A6B5C), Offset(0f, h * 0.915f), Size(w, h * 0.034f))
                drawRect(Color(0xFFA89A86), Offset(0f, h * 0.915f), Size(w, 1.4f * dp))
                drawRect(Color(0xFF584C40), Offset(0f, h * 0.947f), Size(w, 1.4f * dp))
                // our side: grass verge and the porch of a half-timbered house
                drawRect(Color(0xFF2F4A24), Offset(0f, h * 0.949f), Size(w, h * 0.051f))
                val hx1 = w * 0.52f
                drawRect(Color(0xFFD8C9A8), Offset(0f, h * 0.935f), Size(hx1, h * 0.040f))              // wall
                val timber = Color(0xFF3B2A22)
                for (i in 0..5) drawRect(timber, Offset(hx1 * i / 5f - 0.8f * dp, h * 0.935f), Size(1.6f * dp, h * 0.040f))
                drawLine(timber, Offset(0f, h * 0.955f), Offset(hx1, h * 0.955f), 1.4f * dp)
                drawLine(timber, Offset(hx1 * 0.2f, h * 0.955f), Offset(hx1 * 0.4f, h * 0.935f), 1.2f * dp)
                drawLine(timber, Offset(hx1 * 0.6f, h * 0.955f), Offset(hx1 * 0.8f, h * 0.935f), 1.2f * dp)
                drawRect(Color(0xFFFFD98A), Offset(hx1 * 0.62f, h * 0.939f), Size(hx1 * 0.14f, h * 0.014f)) // lit window
                drawRect(timber, Offset(hx1 * 0.62f, h * 0.939f), Size(hx1 * 0.14f, 1.2f * dp))
                val eave = Path().apply {
                    moveTo(-w * 0.02f, h * 0.936f); lineTo(hx1 + w * 0.03f, h * 0.936f)
                    lineTo(hx1 + w * 0.01f, h * 0.918f); lineTo(0f, h * 0.912f); close()
                }
                drawPath(eave, Color(0xFF4A3329))                                                       // porch roof
                drawRect(Color(0xFF6B4A30), Offset(0f, h * 0.975f), Size(hx1 + w * 0.02f, h * 0.025f))   // porch boards
                drawLine(Color(0xFF4F3622), Offset(0f, h * 0.975f), Offset(hx1 + w * 0.02f, h * 0.975f), 1.4f * dp)
                drawRect(Color(0xFF3B2A22), Offset(hx1 - 1.5f * dp, h * 0.935f), Size(3f * dp, h * 0.040f)) // post
                // the farmer (his rocking chair is on his right; he faces the road) 
                val fb = farmerBase(w, h); val fh = farmerHeight(h)
                drawRect(Color(0xFF3C4A63), Offset(fb.x - fh * 0.12f, fb.y - fh * 0.42f), Size(fh * 0.10f, fh * 0.42f))  // legs
                drawRect(Color(0xFF3C4A63), Offset(fb.x + fh * 0.02f, fb.y - fh * 0.42f), Size(fh * 0.10f, fh * 0.42f))
                drawRoundRect(Color(0xFF8C3B3B), Offset(fb.x - fh * 0.16f, fb.y - fh * 0.78f), Size(fh * 0.34f, fh * 0.40f), CornerRadius(fh * 0.06f)) // shirt
                drawCircle(Color(0xFFE0B08A), fh * 0.095f, Offset(fb.x + fh * 0.01f, fb.y - fh * 0.88f))                 // head
                drawArc(Color(0xFF4A4036), 180f, 180f, true, Offset(fb.x - fh * 0.115f, fb.y - fh * 0.99f), Size(fh * 0.25f, fh * 0.20f)) // cap
                drawRect(Color(0xFF4A4036), Offset(fb.x + fh * 0.07f, fb.y - fh * 0.89f), Size(fh * 0.10f, 1.4f * dp))   // peak
                if (!animated) {
                    drawFarmerBroom(w, h, 0f)
                    drawRockingChair(w, h, 0f)
                }
                // warm light on the whole scene
                drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color(0x22FFB36B)), h * 0.70f, h), Offset(0f, h * 0.70f), Size(w, h * 0.30f))
            }
            draw
        }
    )

    // ── Ushiro ────────────────────────────────────────────────────────────────────────────
    //
    // One narrow frame instead of a landscape: a patch of packed earth seen from above at dusk, a hopscotch grid
    // chalked on it, a flat stone tossed onto the second square, and the one thing a child left behind, a wooden
    // spinning top lying on its side with its string. The sun is low on the right, so everything throws its shadow
    // to the left, and the shadow of something out of frame crosses the lower-left corner. The far ground is thrown
    // out of focus, as if the lens had been set on the toy. Wood, chalk, stone and cord only: nothing that looks alive.

    /** Camera over the ground. Plane coordinates: u across (one square wide = 1), z away from us (one row = 1). */
    private const val HS_K = 0.072f          // perspective strength
    private const val HS_HORIZON = -0.783f   // the vanishing line, as a fraction of the height (it is above the screen)
    private const val HS_NEAR = 1.04f        // where z = 0 lands, as a fraction of the height

    private class HsCam(val w: Float, val h: Float) {
        val sq = w * 0.30f
        private val cx = w * 0.47f
        fun s(z: Float): Float = 1f / (1f + HS_K * z)
        fun y(z: Float): Float {
            val top = h * HS_HORIZON
            return top + (h * HS_NEAR - top) * s(z)
        }
        fun x(u: Float, z: Float): Float = cx + u * sq * s(z) + z * w * 0.012f
        fun pt(u: Float, z: Float): Offset = Offset(x(u, z), y(z))
    }

    private val chalkColor = Color(0xFFF1E6CB)

    /** One chalk stroke: a broken main pass and a thin, faint second pass, seven draw calls in all. */
    private fun DrawScope.chalkStroke(a: Offset, b: Offset, width: Float, seed: Int, fade: Float = 1f) {
        val r = Random(seed * 7919L + 17L)
        val pieces = 6
        val jx = (r.nextFloat() - 0.5f) * width * 0.9f
        val jy = (r.nextFloat() - 0.5f) * width * 0.9f
        for (i in 0 until pieces) {
            if (r.nextFloat() < 0.12f) continue   // a gap where the chalk skipped on the grit
            val t0 = i / pieces.toFloat()
            val t1 = (i + 1) / pieces.toFloat()
            val alpha = ((0.30f + 0.30f * r.nextFloat()) * 1.2f).coerceAtMost(0.62f) * fade
            drawLine(
                chalkColor.copy(alpha = alpha),
                Offset(a.x + (b.x - a.x) * t0 + jx, a.y + (b.y - a.y) * t0 + jy),
                Offset(a.x + (b.x - a.x) * t1 + jx, a.y + (b.y - a.y) * t1 + jy),
                width, StrokeCap.Round
            )
        }
        drawLine(chalkColor.copy(alpha = 0.22f * fade), Offset(a.x - jx, a.y - jy), Offset(b.x - jx, b.y - jy), width * 0.55f, StrokeCap.Round)
    }

    /** Hand-written figures 1 to 8 as polylines in a box 1 wide and 1.6 tall (y grows downward). Index 0 is unused. */
    private val HS_GLYPHS: List<FloatArray> = listOf(
        floatArrayOf(),
        floatArrayOf(0.25f, 0.30f, 0.55f, 0.00f, 0.55f, 1.60f),
        floatArrayOf(0.10f, 0.35f, 0.20f, 0.10f, 0.50f, 0.00f, 0.80f, 0.12f, 0.85f, 0.40f, 0.10f, 1.60f, 0.95f, 1.60f),
        floatArrayOf(0.10f, 0.10f, 0.50f, 0.00f, 0.85f, 0.20f, 0.75f, 0.70f, 0.40f, 0.78f, 0.85f, 0.95f, 0.90f, 1.35f, 0.50f, 1.60f, 0.10f, 1.45f),
        floatArrayOf(0.70f, 1.60f, 0.70f, 0.00f, 0.05f, 1.10f, 0.95f, 1.10f),
        floatArrayOf(0.85f, 0.00f, 0.20f, 0.00f, 0.15f, 0.75f, 0.60f, 0.65f, 0.90f, 0.95f, 0.85f, 1.40f, 0.50f, 1.60f, 0.10f, 1.45f),
        floatArrayOf(0.80f, 0.10f, 0.40f, 0.00f, 0.12f, 0.50f, 0.10f, 1.20f, 0.40f, 1.60f, 0.80f, 1.40f, 0.85f, 0.95f, 0.50f, 0.75f, 0.15f, 1.00f),
        floatArrayOf(0.10f, 0.00f, 0.90f, 0.00f, 0.40f, 1.60f),
        floatArrayOf(0.50f, 0.80f, 0.15f, 0.55f, 0.20f, 0.15f, 0.50f, 0.00f, 0.80f, 0.15f, 0.85f, 0.55f, 0.50f, 0.80f, 0.10f, 1.15f, 0.15f, 1.50f, 0.50f, 1.60f, 0.85f, 1.50f, 0.90f, 1.15f, 0.50f, 0.80f)
    )

    /** A chalked figure lying in the plane, centred on ([uc], [zc]), so it narrows with the squares around it. */
    private fun DrawScope.chalkDigit(cam: HsCam, digit: Int, uc: Float, zc: Float, dp: Float) {
        val g = HS_GLYPHS[digit]
        val lean = if (digit % 2 == 0) 0.05f else -0.04f
        val gw = 0.26f
        val gh = 0.46f
        val sc = cam.s(zc)
        for (pass in 0 until 2) {
            val path = Path()
            var i = 0
            while (i < g.size) {
                val v = g[i + 1] / 1.6f - 0.5f   // -0.5 at the top of the figure, 0.5 at the bottom
                val u = uc + (g[i] - 0.5f) * gw - v * lean + pass * 0.006f
                val z = zc - v * gh + pass * 0.004f
                val o = cam.pt(u, z)
                if (i == 0) path.moveTo(o.x, o.y) else path.lineTo(o.x, o.y)
                i += 2
            }
            drawPath(
                path, chalkColor.copy(alpha = if (pass == 0) 0.58f else 0.30f),
                style = Stroke(width = (if (pass == 0) 3.0f else 1.8f) * dp * sc, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }
    }

    /** The hopscotch grid: single, single, double, single, double, then a half-moon at the far end. */
    private fun DrawScope.chalkHopscotch(cam: HsCam, dp: Float) {
        var n = 0
        fun seg(u0: Float, z0: Float, u1: Float, z1: Float) {
            val wd = 3.4f * dp * cam.s((z0 + z1) / 2f)
            chalkStroke(cam.pt(u0, z0), cam.pt(u1, z1), wd, n++)
        }
        // cross lines
        seg(-0.5f, 1f, 0.5f, 1f)
        seg(-1f, 2f, 1f, 2f)
        seg(-1f, 3f, 1f, 3f)
        seg(-1f, 4f, 1f, 4f)
        seg(-1f, 5f, 1f, 5f)
        seg(-0.5f, 0.02f, 0.5f, 0.02f)
        // sides and the two dividers
        seg(-0.5f, 0f, -0.5f, 2f); seg(0.5f, 0f, 0.5f, 2f)
        seg(-1f, 2f, -1f, 3f); seg(1f, 2f, 1f, 3f); seg(0f, 2f, 0f, 3f)
        seg(-0.5f, 3f, -0.5f, 4f); seg(0.5f, 3f, 0.5f, 4f)
        seg(-1f, 4f, -1f, 5f); seg(1f, 4f, 1f, 5f); seg(0f, 4f, 0f, 5f)
        // the half-moon
        val steps = 12
        for (i in 0 until steps) {
            val a0 = PI.toFloat() * i / steps
            val a1 = PI.toFloat() * (i + 1) / steps
            seg(cos(a0), 5f + 0.95f * sin(a0), cos(a1), 5f + 0.95f * sin(a1))
        }
        chalkDigit(cam, 1, 0f, 0.5f, dp)
        chalkDigit(cam, 2, 0f, 1.5f, dp)
        chalkDigit(cam, 3, -0.5f, 2.5f, dp)
        chalkDigit(cam, 4, 0.5f, 2.5f, dp)
        chalkDigit(cam, 5, 0f, 3.5f, dp)
        chalkDigit(cam, 6, -0.5f, 4.5f, dp)
        chalkDigit(cam, 7, 0.5f, 4.5f, dp)
        chalkDigit(cam, 8, 0f, 5.42f, dp)
    }

    /** A hairline crack in dry earth, wandering from [start], with a lit lip on the side that faces the sun. */
    private fun DrawScope.groundCrack(start: Offset, dir: Float, len: Float, seed: Long, dp: Float) {
        val r = Random(seed)
        var p = start
        var a = dir
        val steps = 8
        for (i in 0 until steps) {
            a += (r.nextFloat() - 0.5f) * 1.1f
            val l = len / steps * (0.6f + r.nextFloat() * 0.8f)
            val q = Offset(p.x + cos(a) * l, p.y + sin(a) * l * 0.55f)
            drawLine(Color(0xFF2B1D14).copy(alpha = 0.50f), p, q, 1.3f * dp, StrokeCap.Round)
            drawLine(Color(0xFFE8B97C).copy(alpha = 0.18f), Offset(p.x + 1.2f * dp, p.y + 0.8f * dp), Offset(q.x + 1.2f * dp, q.y + 0.8f * dp), 0.8f * dp)
            p = q
        }
    }

    /** The packed earth: a warm gradient, grit that catches the low sun, a few cracks, scuffs and pebbles. */
    private fun DrawScope.drawUshiroGround(w: Float, h: Float, dp: Float) {
        drawRect(
            Brush.verticalGradient(
                0.00f to Color(0xFF9C6B4C), 0.22f to Color(0xFFC08A55), 0.50f to Color(0xFFA9774A),
                0.78f to Color(0xFF7B5436), 1.00f to Color(0xFF4A3223),
                startY = 0f, endY = h
            )
        )
        // grain that catches the low sun (pale) and the little shadows beside it (dark), in six batched draws:
        // small and soft in the far ground, larger and clearer near the camera
        val r = Random(2024L)
        val pale = Array(3) { mutableListOf<Offset>() }
        val dark = Array(3) { mutableListOf<Offset>() }
        repeat(520) {
            val yf = r.nextFloat()
            val cls = if (yf < 0.35f) 0 else if (yf < 0.70f) 1 else 2
            val x = w * r.nextFloat()
            if (r.nextFloat() < 0.5f) pale[cls].add(Offset(x, h * yf)) else dark[cls].add(Offset(x - dp * (1f + cls), h * yf))
        }
        val grainSize = floatArrayOf(1.2f * dp, 2.0f * dp, 3.0f * dp)
        val grainFocus = floatArrayOf(0.5f, 0.8f, 1f)
        for (c in 0..2) {
            drawPoints(pale[c], PointMode.Points, Color(0xFFF0C48A).copy(alpha = 0.26f * grainFocus[c]), grainSize[c], StrokeCap.Round)
            drawPoints(dark[c], PointMode.Points, Color(0xFF2E1F16).copy(alpha = 0.34f * grainFocus[c]), grainSize[c], StrokeCap.Round)
        }
        // soft pale scuffs where small feet have dragged the dust
        val sr = Random(77L)
        repeat(7) {
            val c = Offset(w * (0.1f + 0.8f * sr.nextFloat()), h * (0.50f + 0.45f * sr.nextFloat()))
            rotate(-25f + 50f * sr.nextFloat(), c) {
                drawOval(Color(0xFFF2CE98).copy(alpha = 0.07f), Offset(c.x - w * 0.09f, c.y - w * 0.014f), Size(w * 0.18f, w * 0.028f))
            }
        }
        groundCrack(Offset(w * 0.08f, h * 0.40f), 0.5f, w * 0.30f, 11L, dp)
        groundCrack(Offset(w * 0.92f, h * 0.47f), 2.6f, w * 0.24f, 12L, dp)
        groundCrack(Offset(w * 0.06f, h * 0.74f), 0.2f, w * 0.22f, 13L, dp)
        groundCrack(Offset(w * 0.96f, h * 0.86f), 3.0f, w * 0.20f, 14L, dp)
        // pebbles, kept off the middle where the game is
        val pr = Random(515L)
        repeat(16) {
            val yf = 0.46f + 0.52f * pr.nextFloat()
            val c = Offset(w * (0.04f + 0.92f * pr.nextFloat()), h * yf)
            if (kotlin.math.abs(c.x - w * 0.47f) < w * 0.22f) return@repeat
            val rr = w * (0.006f + 0.012f * pr.nextFloat()) * (0.5f + yf)
            drawOval(Color(0x55000000), Offset(c.x - rr * 1.9f, c.y - rr * 0.1f), Size(rr * 2.2f, rr * 0.9f))
            drawOval(Color(0xFF7C6650), Offset(c.x - rr, c.y - rr * 0.7f), Size(rr * 2f, rr * 1.4f))
            drawOval(Color(0x66F0C080), Offset(c.x + rr * 0.1f, c.y - rr * 0.6f), Size(rr * 0.8f, rr * 0.5f))
        }
    }

    /** A flat, smooth stone, the marker thrown onto a square. */
    private fun DrawScope.flatStone(c: Offset, r: Float, deg: Float, dp: Float) {
        drawOval(Color(0x55000000), Offset(c.x - r * 1.55f, c.y - r * 0.18f), Size(r * 2.2f, r * 1.0f))
        rotate(deg, c) {
            val p = Path().apply {
                moveTo(c.x - r, c.y - r * 0.10f)
                quadraticBezierTo(c.x - r * 0.80f, c.y - r * 0.55f, c.x - r * 0.10f, c.y - r * 0.60f)
                quadraticBezierTo(c.x + r * 0.70f, c.y - r * 0.62f, c.x + r, c.y - r * 0.12f)
                quadraticBezierTo(c.x + r * 0.85f, c.y + r * 0.48f, c.x + r * 0.05f, c.y + r * 0.52f)
                quadraticBezierTo(c.x - r * 0.75f, c.y + r * 0.50f, c.x - r, c.y - r * 0.10f)
                close()
            }
            drawPath(p, Color(0xFF7B6A5A))
            drawPath(p, Color(0x66F2C58A), style = Stroke(1.2f * dp))
            drawOval(Color(0x33FFFFFF), Offset(c.x - r * 0.15f, c.y - r * 0.45f), Size(r * 0.85f, r * 0.30f))
            drawOval(Color(0x22000000), Offset(c.x - r * 0.70f, c.y + r * 0.05f), Size(r * 0.8f, r * 0.28f))
        }
    }

    /** A stub of chalk, rounded and worn at one end, with a smudge of dust beside it. */
    private fun DrawScope.chalkStick(c: Offset, len: Float, deg: Float) {
        drawOval(Color(0x55000000), Offset(c.x - len * 0.78f, c.y - len * 0.02f), Size(len * 1.0f, len * 0.16f))
        drawOval(chalkColor.copy(alpha = 0.20f), Offset(c.x - len * 0.78f, c.y - len * 0.14f), Size(len * 0.42f, len * 0.22f))
        rotate(deg, c) {
            drawRoundRect(Color(0xFFEFE4C8), Offset(c.x - len / 2f, c.y - len * 0.085f), Size(len, len * 0.17f), CornerRadius(len * 0.05f))
            drawRect(Color(0x33FFFFFF), Offset(c.x - len / 2f, c.y - len * 0.085f), Size(len, len * 0.04f))
            drawRect(Color(0x33000000), Offset(c.x - len / 2f, c.y + len * 0.03f), Size(len, len * 0.055f))
            drawRoundRect(Color(0xFFD9CBA9), Offset(c.x - len / 2f, c.y - len * 0.085f), Size(len * 0.10f, len * 0.17f), CornerRadius(len * 0.05f))
        }
    }

    private fun ginkgoPath(c: Offset, s: Float): Path = Path().apply {
        moveTo(c.x, c.y)
        cubicTo(c.x - s * 0.25f, c.y - s * 0.10f, c.x - s * 0.85f, c.y - s * 0.30f, c.x - s * 0.98f, c.y - s * 0.78f)
        quadraticBezierTo(c.x - s * 0.55f, c.y - s * 1.08f, c.x - s * 0.06f, c.y - s * 0.80f)
        lineTo(c.x, c.y - s * 0.66f)
        lineTo(c.x + s * 0.06f, c.y - s * 0.80f)
        quadraticBezierTo(c.x + s * 0.55f, c.y - s * 1.08f, c.x + s * 0.98f, c.y - s * 0.78f)
        cubicTo(c.x + s * 0.85f, c.y - s * 0.30f, c.x + s * 0.25f, c.y - s * 0.10f, c.x, c.y)
        close()
    }

    /** A fallen ginkgo leaf, a little fan with a notch. [squash] below 1 turns it as if it were tumbling. */
    private fun DrawScope.ginkgoLeaf(c: Offset, s: Float, deg: Float, col: Color, squash: Float = 1f) {
        val path = ginkgoPath(c, s)
        withTransform({
            rotate(deg, c)
            scale(1f, squash, c)
        }) {
            translate(-s * 0.10f, s * 0.08f) { drawPath(path, Color(0x44000000)) }
            drawPath(path, col)
            for (k in -3..3) {
                val tip = Offset(c.x + k * s * 0.30f, c.y - s * (0.86f - kotlin.math.abs(k) * 0.04f))
                drawLine(Color(0x55794A12), c, tip, 0.9f)
            }
            drawPath(path, Color(0x44FFF0B0), style = Stroke(1.0f))
        }
    }

    /**
     * A wooden spinning top lying on its side, iron tip to the left, lit from the right. Returns the point on the
     * little knob at the other end where the string is tied.
     */
    private fun DrawScope.toyTopOnItsSide(c: Offset, len: Float, deg: Float, dp: Float): Offset {
        // the cast shadow, long and thrown to the left by the low sun
        drawOval(Color(0x33000000), Offset(c.x - len * 0.98f, c.y - len * 0.02f), Size(len * 1.25f, len * 0.46f))
        drawOval(Color(0x55000000), Offset(c.x - len * 0.80f, c.y + len * 0.06f), Size(len * 1.00f, len * 0.34f))
        rotate(deg, c) {
            // contact shadow under the belly
            drawOval(Color(0x66000000), Offset(c.x - len * 0.30f, c.y + len * 0.20f), Size(len * 0.60f, len * 0.14f))
            // iron tip
            val tip = Path().apply {
                moveTo(c.x - len * 0.28f, c.y - len * 0.065f)
                lineTo(c.x - len * 0.52f, c.y + len * 0.005f)
                lineTo(c.x - len * 0.28f, c.y + len * 0.065f)
                close()
            }
            drawPath(tip, Color(0xFF59544D))
            drawLine(Color(0xFFB9B2A4), Offset(c.x - len * 0.30f, c.y - len * 0.045f), Offset(c.x - len * 0.50f, c.y), 1f * dp)
            // the barrel, painted in rings
            val l = c.x - len * 0.34f
            val bw = len * 0.64f
            val top = c.y - len * 0.27f
            val bh = len * 0.54f
            val barrel = Path().apply { addOval(Rect(l, top, l + bw, top + bh)) }
            clipPath(barrel) {
                val fr = floatArrayOf(0f, 0.20f, 0.30f, 0.70f, 0.80f, 1f)
                val cols = listOf(Color(0xFFA8432F), Color(0xFFD8C79B), Color(0xFF3F6A86), Color(0xFFD8C79B), Color(0xFFA8432F))
                for (i in 0 until 5) drawRect(cols[i], Offset(l + bw * fr[i], top), Size(bw * (fr[i + 1] - fr[i]), bh))
                drawRect(
                    Brush.verticalGradient(0f to Color(0x44FFFFFF), 0.45f to Color.Transparent, 1f to Color(0x66000000), startY = top, endY = top + bh),
                    Offset(l, top), Size(bw, bh)
                )
                drawRect(
                    Brush.horizontalGradient(0f to Color.Transparent, 1f to Color(0x33FFC07A), startX = l, endX = l + bw),
                    Offset(l, top), Size(bw, bh)
                )
                drawRoundRect(Color(0x55FFFFFF), Offset(c.x - len * 0.10f, c.y - len * 0.21f), Size(len * 0.34f, len * 0.045f), CornerRadius(len * 0.02f))
                for (i in 1..4) drawLine(Color(0x44000000), Offset(l + bw * fr[i], top), Offset(l + bw * fr[i], top + bh), 0.8f * dp)
            }
            drawPath(barrel, Color(0x77000000), style = Stroke(1.3f * dp))
            // the knob the string is wound from
            drawRoundRect(Color(0xFF8A6A44), Offset(c.x + len * 0.28f, c.y - len * 0.07f), Size(len * 0.13f, len * 0.14f), CornerRadius(len * 0.03f))
            drawRect(Color(0x33FFFFFF), Offset(c.x + len * 0.28f, c.y - len * 0.07f), Size(len * 0.13f, len * 0.03f))
            drawLine(Color(0xFFD2BF93), Offset(c.x + len * 0.33f, c.y - len * 0.07f), Offset(c.x + len * 0.33f, c.y + len * 0.07f), len * 0.025f)
        }
        val a = deg * PI.toFloat() / 180f
        val d = len * 0.40f
        return Offset(c.x + d * cos(a), c.y + d * sin(a))
    }

    /** The top's cotton string, lying in loose curves across the grid and ending in a knot. */
    private fun DrawScope.topString(s: Offset, len: Float, dp: Float) {
        val path = Path().apply {
            moveTo(s.x, s.y)
            cubicTo(s.x + len * 0.18f, s.y - len * 0.02f, s.x + len * 0.30f, s.y + len * 0.18f, s.x + len * 0.18f, s.y + len * 0.34f)
            cubicTo(s.x + len * 0.08f, s.y + len * 0.46f, s.x - len * 0.12f, s.y + len * 0.40f, s.x - len * 0.04f, s.y + len * 0.56f)
            cubicTo(s.x + len * 0.02f, s.y + len * 0.66f, s.x + len * 0.30f, s.y + len * 0.70f, s.x + len * 0.46f, s.y + len * 0.60f)
        }
        val wd = max(2.2f * dp, len * 0.026f)
        translate(-len * 0.03f, len * 0.02f) { drawPath(path, Color(0x55000000), style = Stroke(wd, cap = StrokeCap.Round)) }
        drawPath(path, Color(0xFFD2BF93), style = Stroke(wd, cap = StrokeCap.Round))
        drawPath(path, Color(0x55794A12), style = Stroke(wd * 0.55f, cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(2f * dp, 3f * dp))))
        translate(len * 0.004f, -len * 0.004f) { drawPath(path, Color(0x66FFF3CF), style = Stroke(wd * 0.30f, cap = StrokeCap.Round)) }
        val knot = Offset(s.x + len * 0.46f, s.y + len * 0.60f)
        drawCircle(Color(0xFFB9A47A), wd * 0.95f, knot)
        drawCircle(Color(0x66FFF3CF), wd * 0.30f, Offset(knot.x + wd * 0.25f, knot.y - wd * 0.25f))
    }

    /**
     * Further back, already going soft: the edge of a plank walk in the top-left corner, a chalked ring for the circle
     * game the title comes from, and a few glass marbles beside it.
     */
    private fun DrawScope.drawUshiroFarGame(cam: HsCam, w: Float, h: Float, dp: Float) {
        val pw = w * 0.62f
        val ph = h * 0.115f
        drawPath(Path().apply { moveTo(0f, ph); lineTo(pw, 0f); lineTo(pw + w * 0.04f, 0f); lineTo(0f, ph * 1.30f); close() }, Color(0x44000000))
        drawPath(Path().apply { moveTo(0f, 0f); lineTo(pw, 0f); lineTo(0f, ph); close() }, Color(0xFF6A4A36))
        for (i in 1..3) {
            val k = i / 4f
            drawLine(Color(0x66231710), Offset(pw * k, 0f), Offset(0f, ph * k), 1.4f * dp)
        }
        drawLine(Color(0x88F0B070), Offset(pw, 0f), Offset(0f, ph), 1.6f * dp)
        // the ring
        val cu = -0.95f
        val cz = 10.4f
        var n = 100
        val steps = 28
        for (i in 0 until steps) {
            val a0 = 2f * PI.toFloat() * i / steps
            val a1 = 2f * PI.toFloat() * (i + 1) / steps
            chalkStroke(
                cam.pt(cu + 1.35f * cos(a0), cz + 1.5f * sin(a0)), cam.pt(cu + 1.35f * cos(a1), cz + 1.5f * sin(a1)),
                3.2f * dp * cam.s(cz), n++, 0.75f
            )
        }
        for (i in 0 until 10) {
            val a0 = 2f * PI.toFloat() * i / 10
            val a1 = 2f * PI.toFloat() * (i + 1) / 10
            chalkStroke(
                cam.pt(cu + 0.30f * cos(a0), cz + 0.34f * sin(a0)), cam.pt(cu + 0.30f * cos(a1), cz + 0.34f * sin(a1)),
                2.6f * dp * cam.s(cz), n++, 0.75f
            )
        }
        // marbles
        val marbles = listOf(
            Triple(0.90f, 9.6f, Color(0xFF5E9AA0)), Triple(1.25f, 10.3f, Color(0xFFD49A3A)),
            Triple(0.70f, 10.7f, Color(0xFFA8432F)), Triple(1.55f, 9.3f, Color(0xFF6E9A6A))
        )
        for ((u, z, col) in marbles) {
            val c = cam.pt(u, z)
            val r = w * 0.034f * cam.s(z)
            drawOval(Color(0x55000000), Offset(c.x - r * 1.7f, c.y + r * 0.1f), Size(r * 2.2f, r * 0.9f))
            drawCircle(col, r, c)
            drawCircle(Color(0xFFEADBB5).copy(alpha = 0.55f), r * 0.50f, Offset(c.x + r * 0.10f, c.y + r * 0.05f))
            drawCircle(Color.White.copy(alpha = 0.55f), r * 0.20f, Offset(c.x - r * 0.38f, c.y - r * 0.40f))
        }
    }

    /** The far ground thrown out of focus: a warm veil, and soft discs of light from the low sun. */
    private fun DrawScope.drawUshiroDepth(w: Float, h: Float, dp: Float) {
        val band = h * 0.42f
        drawRect(
            Brush.verticalGradient(0f to Color(0xFFE2A56A).copy(alpha = 0.55f), 1f to Color.Transparent, startY = 0f, endY = band),
            Offset.Zero, Size(w, band)
        )
        val b = Random(88L)
        repeat(9) {
            val c = Offset(w * b.nextFloat(), h * (0.03f + 0.26f * b.nextFloat()))
            val rr = w * (0.025f + 0.045f * b.nextFloat())
            drawCircle(Color(0xFFFFD9A0).copy(alpha = 0.06f + 0.08f * b.nextFloat()), rr, c)
            drawCircle(Color(0xFFFFE6BD).copy(alpha = 0.10f), rr, c, style = Stroke(1.2f * dp))
        }
    }

    /** One out-of-frame shadow across the lower-left corner, soft at its edge. */
    private fun DrawScope.drawUshiroShade(w: Float, h: Float) {
        for (i in 0 until 4) {
            val p = Path().apply {
                moveTo(0f, h * (0.50f + 0.035f * i))
                lineTo(w * (0.72f - 0.045f * i), h)
                lineTo(0f, h)
                close()
            }
            drawPath(p, Color(0xFF1A0F12).copy(alpha = 0.11f))
        }
    }

    /** The whole narrow frame, bottom to top. */
    private fun DrawScope.drawUshiroFrame(w: Float, h: Float, dp: Float) {
        val cam = HsCam(w, h)
        drawUshiroGround(w, h, dp)
        chalkHopscotch(cam, dp)
        // the marker stone on the second square, and what the wind left around the grid
        flatStone(cam.pt(-0.10f, 1.45f), w * 0.050f * cam.s(1.45f), -8f, dp)
        ginkgoLeaf(cam.pt(-1.42f, 3.55f), w * 0.075f, -35f, Color(0xFFD9A63A))
        ginkgoLeaf(cam.pt(1.55f, 5.00f), w * 0.045f, 70f, Color(0xFFC98F2A))
        chalkStick(cam.pt(1.22f, 0.95f), w * 0.11f, -14f)
        drawUshiroFarGame(cam, w, h, dp)
        drawUshiroShade(w, h)
        // sunlight raking in from the right
        drawRect(Brush.horizontalGradient(0f to Color.Transparent, 1f to Color(0x33FFB868), startX = w * 0.35f, endX = w))
        drawUshiroDepth(w, h, dp)
        // the top, lying across the double square, with its string
        val len = w * 0.30f
        val knob = toyTopOnItsSide(cam.pt(0.58f, 2.55f), len, -22f, dp)
        topString(knob, len, dp)
        // old film, kept still: a sepia wash, one frozen layer of grain and dust, and a soft vignette
        drawRect(Color(0x1F8A5A2B))
        drawFilmDamage(w, h, dp, 0.37f)
        drawRect(
            Brush.radialGradient(
                0.50f to Color.Transparent, 1f to Color(0xB3000000),
                center = Offset(w / 2f, h / 2f), radius = max(w, h) * 0.74f
            )
        )
    }

    /** A ginkgo leaf blown slowly across the far ground. Drawn by the Animate layer only; [t] is time in seconds. */
    internal fun DrawScope.drawDriftLeaf(w: Float, h: Float, t: Float) {
        val k = (t % 26f) / 14f
        if (k > 1f) return
        val x = w * (1.10f - 1.20f * k)
        val y = h * (0.30f + 0.06f * sin(k * 9.4f))
        val squash = 0.25f + 0.75f * kotlin.math.abs(cos(k * 11f))
        ginkgoLeaf(Offset(x, y), w * 0.040f, -60f + 300f * k, Color(0xFFD9A63A).copy(alpha = 0.85f), squash)
    }

    /**
     * The old-film look: a fine grain and a few dust specks, drawn once as a single frozen frame (the still scene passes
     * a fixed [t]). It is deliberately never animated, because flickering grain is tiring to look at.
     */
    internal fun DrawScope.drawFilmDamage(w: Float, h: Float, dp: Float, t: Float) {
        val frame = (t * 12f).toInt()
        val r = Random(frame * 7919L + 13L)
        drawRect(Color.Black.copy(alpha = 0.04f))
        val lightSpecks = mutableListOf<Offset>()
        val darkSpecks = mutableListOf<Offset>()
        repeat(150) {
            val at = Offset(r.nextFloat() * w, r.nextFloat() * h)
            if (r.nextFloat() < 0.6f) lightSpecks.add(at) else darkSpecks.add(at)
        }
        drawPoints(lightSpecks, PointMode.Points, Color.White.copy(alpha = 0.08f), 1.6f * dp, StrokeCap.Square)
        drawPoints(darkSpecks, PointMode.Points, Color.Black.copy(alpha = 0.08f), 1.6f * dp, StrokeCap.Square)
        if (frame % 9 < 3) {
            val x = w * (0.10f + 0.80f * Random(frame / 9 * 31L + 5L).nextFloat())
            drawLine(Color.White.copy(alpha = 0.10f), Offset(x, 0f), Offset(x + 3f * dp * r.nextFloat(), h), 0.8f * dp)
        }
        val d = Random((t * 5f).toInt() * 104729L + 3L)
        repeat(7) {
            drawCircle(Color.Black.copy(alpha = 0.30f), dp * (0.6f + d.nextFloat() * 1.6f), Offset(d.nextFloat() * w, d.nextFloat() * h))
        }
    }

    private fun ushiro() = DayTheme(
        title = "Ushiro", subtitle = "A spinning top and a hopscotch grid, left in the dust at dusk",
        accent = Color(0xFFE8A25C),
        scheme = darkColorScheme(
            primary = Color(0xFFE8A25C), onPrimary = Color(0xFF3A2000),
            secondary = Color(0xFF8FB0A8), onSecondary = Color(0xFF14261F),
            tertiary = Color(0xFFD08A86),
            background = Color(0xFF2A211F), surface = Color(0xFF33292A), surfaceVariant = Color(0xFF433638),
            onBackground = Color(0xFFF4E6D2), onSurface = Color(0xFFF4E6D2), outline = Color(0xFF9A8472)
        ),
        // The scene covers the whole screen with ground; the ramp only has to match it (it also feeds the theme swatch).
        sky = listOf(
            0.00f to Color(0xFF8E5E4A), 0.22f to Color(0xFFB57C52), 0.40f to Color(0xFFC38A55),
            0.52f to Color(0xFFB8804E), 0.60f to Color(0xFFA9774A), 0.66f to Color(0xFF9A6A42),
            0.70f to Color(0xFF8A5E3C), 0.84f to Color(0xFF6E4A32), 0.94f to Color(0xFF4A3223), 1.00f to Color(0xFF2A1F19)
        ),
        glows = { w, h ->
            listOf(
                halo(Offset(w * 1.05f, h * 0.55f), w * 1.0f, Color(0xFFFFC07A), 0.30f),
                halo(Offset(w * 0.64f, h * 0.76f), w * 0.35f, Color(0xFFFFB066), 0.10f)
            )
        },
        scene = { _ ->
            val w = size.width; val h = size.height; val dp = density
            val draw: DrawScope.() -> Unit = { drawUshiroFrame(w, h, dp) }
            draw
        }
    )

    /**
     * Three ribbons of northern light: a bright lower edge fading smoothly upward.
     * [t] is time in seconds (0 for the still picture). Alpha is kept low on purpose so text stays readable.
     */
    internal fun DrawScope.drawAurora(w: Float, h: Float, dp: Float, t: Float) {
        for (r in AURORA_RIBBONS) {
            val steps = 48
            val bottom = FloatArray(steps + 1)
            val top = FloatArray(steps + 1)
            var minTop = Float.MAX_VALUE
            var maxBottom = 0f
            for (i in 0..steps) {
                val u = i / steps.toFloat()
                val a = r.cycles * 2f * PI.toFloat() * u + r.phase + t * r.speed
                bottom[i] = h * (r.y + r.amp * sin(a) + 0.012f * sin(3.1f * a + t * 0.5f))
                top[i] = bottom[i] - h * r.height * (0.75f + 0.25f * sin(1.7f * a + 1f + t * 0.3f))
                if (top[i] < minTop) minTop = top[i]
                if (bottom[i] > maxBottom) maxBottom = bottom[i]
            }
            val c = r.color
            val brush = Brush.verticalGradient(
                0.00f to Color.Transparent,
                0.55f to c.copy(alpha = r.alpha * 0.45f),
                0.88f to c.copy(alpha = r.alpha),
                1.00f to c.copy(alpha = r.alpha * 0.30f),
                startY = minTop, endY = maxBottom
            )
            val band = Path().apply {
                moveTo(0f, top[0])
                for (i in 1..steps) lineTo(w * i / steps, top[i])
                for (i in steps downTo 0) lineTo(w * i / steps, bottom[i])
                close()
            }
            drawPath(band, brush)
        }
    }

    private class AuroraRibbon(
        val color: Color, val y: Float, val amp: Float, val cycles: Float, val alpha: Float,
        val phase: Float, val speed: Float, val height: Float
    )

    private val AURORA_RIBBONS = listOf(
        AuroraRibbon(Color(0xFF2BE59A), 0.40f, 0.040f, 1.3f, 0.30f, 0.0f, 0.35f, 0.26f),
        AuroraRibbon(Color(0xFF3DD6E8), 0.33f, 0.050f, 1.0f, 0.22f, 1.7f, 0.28f, 0.22f),
        AuroraRibbon(Color(0xFF8A5CFF), 0.26f, 0.045f, 1.6f, 0.20f, 3.1f, 0.22f, 0.18f)
    )
}

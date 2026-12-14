package com.mucephei.app.ui.intro

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

enum class SceneKind { CAPSULE, HAVEN, OASIS }

/**
 * One of the three introduction scenes.
 *
 * [progress] runs 0..1 over the scene; [clock] is a free-running time in seconds for ambient motion (twinkling,
 * flames, wind). Both are read inside the draw block, so a running scene redraws without recomposing.
 */
@Composable
fun IntroScene(kind: SceneKind, progress: () -> Float, clock: () -> Float, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.fillMaxSize()) {
        val t = progress()
        val c = clock()
        when (kind) {
            SceneKind.CAPSULE -> capsuleScene(t, c)
            SceneKind.HAVEN -> havenScene(t, c)
            SceneKind.OASIS -> oasisScene(t, c)
        }
    }
}

// ---- helpers ---------------------------------------------------------------------------------------------------

private fun seg(t: Float, a: Float, b: Float) = ((t - a) / (b - a)).coerceIn(0f, 1f)
private fun ease(x: Float) = x * x * (3f - 2f * x)
private fun mix(a: Color, b: Color, f: Float) = lerp(a, b, f.coerceIn(0f, 1f))
private fun mixF(a: Float, b: Float, f: Float) = a + (b - a) * f

private val STARS = Random(7).let { r -> List(48) { Triple(r.nextFloat(), r.nextFloat() * 0.55f, r.nextFloat() * 6.28f) } }

/** Draws [block] as one translucent layer, so overlapping shapes fade together. */
private fun DrawScope.layerAlpha(a: Float, block: DrawScope.() -> Unit) {
    if (a <= 0f) return
    if (a >= 0.999f) { block(); return }
    val paint = androidx.compose.ui.graphics.Paint().apply { alpha = a }
    drawContext.canvas.saveLayer(androidx.compose.ui.geometry.Rect(0f, 0f, size.width, size.height), paint)
    block()
    drawContext.canvas.restore()
}

private fun DrawScope.glow(c: Offset, r: Float, color: Color, a: Float) {
    if (a <= 0f) return
    drawCircle(
        brush = Brush.radialGradient(listOf(color.copy(alpha = a.coerceIn(0f, 1f)), Color.Transparent), center = c, radius = r),
        radius = r,
        center = c
    )
}

private fun DrawScope.stars(alpha: Float, clock: Float, maxY: Float) {
    if (alpha <= 0f) return
    for ((i, s) in STARS.withIndex()) {
        val tw = 0.55f + 0.45f * sin(clock * 1.6f + s.third)
        drawCircle(Color.White.copy(alpha = alpha * tw), 1.2f + (i % 3) * 0.5f, Offset(s.first * size.width, s.second * maxY))
    }
}

/** A small hooded figure with a staff. [y] is the ground under the feet; [lit] lights the staff's lantern. */
private fun DrawScope.searcher(x: Float, y: Float, s: Float, walk: Float, lit: Float, body: Color) {
    val swing = sin(walk) * 5f * s
    drawLine(body, Offset(x, y - 16 * s), Offset(x - swing, y), 4f * s, StrokeCap.Round)
    drawLine(body, Offset(x, y - 16 * s), Offset(x + swing, y), 4f * s, StrokeCap.Round)
    val cloak = Path().apply {
        moveTo(x - 8 * s, y - 14 * s)
        lineTo(x + 8 * s, y - 14 * s)
        lineTo(x + 4 * s, y - 36 * s)
        lineTo(x - 4 * s, y - 36 * s)
        close()
    }
    drawPath(cloak, body)
    drawCircle(body, 5.5f * s, Offset(x, y - 42 * s))
    drawLine(body, Offset(x + 11 * s, y), Offset(x + 11 * s, y - 50 * s), 2.6f * s, StrokeCap.Round)
    if (lit > 0f) {
        val top = Offset(x + 11 * s, y - 52 * s)
        glow(top, 34 * s, Color(0xFFFFD27A), 0.8f * lit)
        drawCircle(Color(0xFFFFF1C2).copy(alpha = lit), 3.6f * s, top)
    }
}

private fun DrawScope.note(center: Offset, w: Float, deg: Float, alpha: Float) {
    if (alpha <= 0f) return
    rotate(deg, pivot = center) {
        val tl = Offset(center.x - w / 2, center.y - w * 0.6f)
        drawRoundRect(Color(0xFFFFF1D0).copy(alpha = alpha), tl, Size(w, w * 1.2f), CornerRadius(2f, 2f))
        for (k in 0..2) {
            val ly = tl.y + w * (0.3f + 0.22f * k)
            drawLine(Color(0xFF8A7A5A).copy(alpha = alpha * 0.7f), Offset(tl.x + w * 0.15f, ly), Offset(tl.x + w * 0.85f, ly), 1.2f)
        }
    }
}

// ---- scene 1: the ruined cottage and the time capsule ----------------------------------------------------------

private fun DrawScope.capsuleScene(t: Float, clock: Float) {
    val w = size.width
    val h = size.height
    val dawn = ease(t)
    val horizon = h * 0.62f
    val groundY = h * 0.68f

    // Sky: deep night that slowly turns to dawn.
    drawRect(
        Brush.verticalGradient(
            listOf(
                mix(Color(0xFF080B24), Color(0xFF2F3E7A), dawn),
                mix(Color(0xFF1B1B45), Color(0xFFB66A8C), dawn),
                mix(Color(0xFF2A2350), Color(0xFFF4A860), dawn)
            ),
            startY = 0f, endY = horizon + h * 0.05f
        )
    )
    stars(1f - dawn * 0.85f, clock, horizon)
    glow(Offset(w * 0.8f, horizon), w * 0.75f, Color(0xFFFFC27A), 0.12f + 0.55f * dawn)

    // Far hills and the ground.
    val hills = Path().apply {
        moveTo(0f, h * 0.6f)
        quadraticBezierTo(w * 0.25f, h * 0.5f, w * 0.5f, h * 0.6f)
        quadraticBezierTo(w * 0.8f, h * 0.68f, w, h * 0.57f)
        lineTo(w, h); lineTo(0f, h); close()
    }
    drawPath(hills, mix(Color(0xFF1B1633), Color(0xFF5B3A52), dawn))
    val ground = Path().apply {
        moveTo(0f, groundY)
        quadraticBezierTo(w * 0.5f, groundY - h * 0.03f, w, groundY + h * 0.01f)
        lineTo(w, h); lineTo(0f, h); close()
    }
    drawPath(ground, mix(Color(0xFF120E1F), Color(0xFF2B1D2B), dawn))

    // The cottage: broken walls, a doorway, rafters that no longer meet.
    val x0 = w * 0.1f
    val cw = w * 0.64f
    val wh = h * 0.23f
    val wallColor = mix(Color(0xFF0E0B1A), Color(0xFF2A1E2C), dawn * 0.8f)
    val walls = Path().apply {
        moveTo(x0, groundY)
        lineTo(x0, groundY - wh)
        lineTo(x0 + cw * 0.07f, groundY - wh * 1.08f)
        lineTo(x0 + cw * 0.14f, groundY - wh * 0.82f)
        lineTo(x0 + cw * 0.2f, groundY - wh * 0.95f)
        lineTo(x0 + cw * 0.31f, groundY - wh * 0.72f)
        lineTo(x0 + cw * 0.4f, groundY - wh * 0.82f)
        lineTo(x0 + cw * 0.5f, groundY - wh * 0.6f)
        lineTo(x0 + cw * 0.62f, groundY - wh * 0.78f)
        lineTo(x0 + cw * 0.72f, groundY - wh * 0.55f)
        lineTo(x0 + cw * 0.84f, groundY - wh * 0.7f)
        lineTo(x0 + cw, groundY - wh * 0.4f)
        lineTo(x0 + cw, groundY)
        close()
    }
    drawPath(walls, wallColor)
    // Chimney stump
    drawRect(wallColor, Offset(x0 + cw * 0.8f, groundY - wh * 1.15f), Size(cw * 0.07f, wh * 0.5f))
    // Rafters
    val wood = mix(Color(0xFF1A130F), Color(0xFF3A2A22), dawn)
    drawLine(wood, Offset(x0, groundY - wh), Offset(x0 + cw * 0.3f, groundY - wh * 1.65f), 7f, StrokeCap.Round)
    drawLine(wood, Offset(x0 + cw * 0.12f, groundY - wh * 1.0f), Offset(x0 + cw * 0.3f, groundY - wh * 1.65f), 5f, StrokeCap.Round)
    drawLine(wood, Offset(x0 + cw * 0.62f, groundY - wh * 0.78f), Offset(x0 + cw * 0.46f, groundY - wh * 1.45f), 6f, StrokeCap.Round)
    // Doorway and window with a faint warmth inside
    val doorX = x0 + cw * 0.5f
    val doorW = cw * 0.13f
    val doorH = wh * 0.62f
    drawRoundRect(Color(0xFF050409), Offset(doorX - doorW / 2, groundY - doorH), Size(doorW, doorH), CornerRadius(doorW / 2, doorW / 2))
    drawRect(Color(0xFF050409), Offset(doorX - doorW / 2, groundY - doorH * 0.5f), Size(doorW, doorH * 0.5f))
    glow(Offset(doorX, groundY - doorH * 0.45f), cw * 0.18f, Color(0xFFFFA45C), 0.1f + 0.1f * sin(clock * 3f) + 0.2f * dawn)
    drawRoundRect(Color(0xFF050409), Offset(x0 + cw * 0.18f, groundY - wh * 0.78f), Size(cw * 0.07f, wh * 0.3f), CornerRadius(4f, 4f))

    // The time capsule, standing on a flat stone in front of the doorway.
    val capX = w * 0.52f
    val bw = w * 0.13f
    val bh = h * 0.1f
    val capBase = groundY + h * 0.11f
    drawOval(Color(0xFF0A0710), Offset(capX - bw * 0.8f, capBase - h * 0.012f), Size(bw * 1.6f, h * 0.03f))
    val capA = ease(seg(t, 0.12f, 0.28f))
    val open = ease(seg(t, 0.30f, 0.48f)) * (1f - ease(seg(t, 0.74f, 0.80f)))
    val bodyTop = capBase - bh
    val brass = Color(0xFFB08A4C)
    // A soft beacon first marks the spot, then the capsule itself fades in.
    glow(Offset(capX, bodyTop + bh * 0.5f), bw * 2.2f, Color(0xFFFFD27A), 0.5f * capA * (0.75f + 0.25f * sin(clock * 2.4f)))
    layerAlpha(capA) {
        drawRoundRect(brass, Offset(capX - bw / 2, bodyTop), Size(bw, bh), CornerRadius(bw * 0.28f, bw * 0.28f))
        drawRect(Color(0xFF7A5C2E), Offset(capX - bw / 2, bodyTop + bh * 0.3f), Size(bw, bh * 0.08f))
        drawRect(Color(0xFF7A5C2E), Offset(capX - bw / 2, bodyTop + bh * 0.66f), Size(bw, bh * 0.08f))
        drawRect(Color(0xFFF3D9A0).copy(alpha = 0.55f), Offset(capX - bw * 0.32f, bodyTop + bh * 0.1f), Size(bw * 0.07f, bh * 0.8f))
    }
    // Opening glow and beam
    if (open > 0f) {
        val beam = Path().apply {
            moveTo(capX - bw * 0.4f, bodyTop)
            lineTo(capX + bw * 0.4f, bodyTop)
            lineTo(capX + bw * 1.3f, bodyTop - h * 0.42f)
            lineTo(capX - bw * 1.3f, bodyTop - h * 0.42f)
            close()
        }
        drawPath(
            beam,
            Brush.verticalGradient(
                listOf(Color.Transparent, Color(0xFFFFD27A).copy(alpha = 0.4f * open)),
                startY = bodyTop - h * 0.42f, endY = bodyTop
            )
        )
        glow(Offset(capX, bodyTop), bw * 1.5f, Color(0xFFFFD27A), 0.6f * open)
    }
    // Lid: lifts and tips back on a hinge, then closes again.
    val lidH = bh * 0.3f
    val lift = open * bh * 0.55f
    layerAlpha(capA) {
        rotate(-open * 38f, pivot = Offset(capX + bw / 2, bodyTop - lift)) {
            drawRoundRect(Color(0xFFC49A58), Offset(capX - bw / 2, bodyTop - lidH - lift), Size(bw, lidH), CornerRadius(bw * 0.3f, bw * 0.3f))
        }
    }

    // Notes drift down out of the sky into the capsule, one after another.
    for (i in 0 until 5) {
        val p = ease(seg(t, 0.50f + 0.04f * i, 0.60f + 0.04f * i))
        if (p <= 0f || p >= 1f) continue
        val sx = w * (0.18f + 0.15f * i)
        val sy = h * (0.14f + 0.05f * ((i * 3) % 4))
        val x = mixF(sx, capX, p) + sin(clock * 2f + i) * 10f * (1f - p)
        val y = mixF(sy, bodyTop - lift, p) + sin(clock * 3f + i) * 4f * (1f - p)
        note(Offset(x, y), 18f * (1f - 0.5f * p), i * 37f + clock * 40f * (1f - p), 1f - p * p * p)
    }

    // The searcher comes back across the hills with something that glows.
    val walkP = ease(seg(t, 0.76f, 1.0f))
    if (t > 0.74f) {
        val sx = mixF(w * 1.06f, doorX + doorW * 1.6f, walkP)
        searcher(sx, groundY + h * 0.035f, h * 0.0022f, sx * 0.05f, 1f - 0.4f * walkP, Color(0xFF0A0710))
    }

    // Fireflies
    for (i in 0 until 14) {
        val a = clock * (0.3f + 0.04f * i) + i * 1.7f
        val fx = x0 + cw * (0.1f + 0.8f * ((i * 0.37f) % 1f)) + cos(a) * 24f
        val fy = groundY - wh * (0.2f + 0.9f * ((i * 0.61f) % 1f)) + sin(a * 1.3f) * 16f
        glow(Offset(fx, fy), 9f, Color(0xFFFFE08A), 0.35f + 0.35f * sin(clock * 2f + i))
    }
}

// ---- scene 2: inside Haven -------------------------------------------------------------------------------------

private fun DrawScope.havenScene(t: Float, clock: Float) {
    val w = size.width
    val h = size.height
    drawRect(Brush.verticalGradient(listOf(Color(0xFF150C0A), Color(0xFF2A1810), Color(0xFF120A07))))

    // Stone wall courses
    val rnd = Random(3)
    val rows = 9
    for (r in 0 until rows) {
        val y = h * 0.04f + r * (h * 0.075f)
        var x = if (r % 2 == 0) -w * 0.05f else -w * 0.12f
        while (x < w) {
            val bw = w * (0.13f + rnd.nextFloat() * 0.08f)
            val tone = 0.06f + rnd.nextFloat() * 0.06f
            drawRoundRect(Color(0xFF8C6A55).copy(alpha = tone), Offset(x + 2f, y + 2f), Size(bw - 4f, h * 0.075f - 4f), CornerRadius(6f, 6f))
            x += bw
        }
    }

    // A hole in the roof: night sky, stars and a pale beam.
    val hole = Path().apply {
        moveTo(w * 0.66f, 0f)
        lineTo(w * 0.98f, 0f)
        lineTo(w * 0.94f, h * 0.1f)
        lineTo(w * 0.84f, h * 0.07f)
        lineTo(w * 0.76f, h * 0.13f)
        lineTo(w * 0.69f, h * 0.06f)
        close()
    }
    drawPath(hole, Color(0xFF0B1030))
    for (i in 0 until 7) {
        drawCircle(Color.White.copy(alpha = 0.4f + 0.4f * sin(clock * 1.7f + i)), 1.4f, Offset(w * (0.7f + 0.04f * i), h * (0.015f + 0.012f * (i % 3))))
    }
    val beam = Path().apply {
        moveTo(w * 0.7f, h * 0.06f); lineTo(w * 0.94f, h * 0.06f)
        lineTo(w * 0.98f, h * 0.9f); lineTo(w * 0.62f, h * 0.9f); close()
    }
    drawPath(beam, Brush.verticalGradient(listOf(Color(0xFF9DB4FF).copy(alpha = 0.10f), Color.Transparent), startY = h * 0.06f, endY = h * 0.9f))

    // Floor
    drawRect(Color(0xFF0E0806), Offset(0f, h * 0.74f), Size(w, h * 0.26f))
    for (i in 0..5) {
        drawLine(Color(0xFF000000).copy(alpha = 0.35f), Offset(0f, h * (0.78f + 0.04f * i)), Offset(w, h * (0.78f + 0.04f * i)), 2f)
    }

    // Hearth and fire
    val hx = w * 0.26f
    val hy = h * 0.74f
    val hw = w * 0.34f
    val hh = h * 0.3f
    drawRoundRect(Color(0xFF1B1210), Offset(hx - hw / 2 - 16f, hy - hh - 16f), Size(hw + 32f, hh + 16f), CornerRadius(30f, 30f))
    drawRoundRect(Color(0xFF050302), Offset(hx - hw / 2, hy - hh), Size(hw, hh), CornerRadius(hw * 0.3f, hw * 0.3f))
    val flick = 0.85f + 0.15f * sin(clock * 9f) * cos(clock * 5.3f)
    glow(Offset(hx, hy - hh * 0.35f), w * 0.7f, Color(0xFFFF8A3C), 0.28f * flick)
    for (i in 0 until 5) {
        val fx = hx + (i - 2) * hw * 0.14f
        val fh = hh * (0.4f + 0.3f * (1f - abs(i - 2) * 0.3f)) * (0.8f + 0.25f * sin(clock * (6f + i) + i))
        val flame = Path().apply {
            moveTo(fx - hw * 0.07f, hy)
            quadraticBezierTo(fx - hw * 0.08f, hy - fh * 0.6f, fx + sin(clock * 4f + i) * 6f, hy - fh)
            quadraticBezierTo(fx + hw * 0.08f, hy - fh * 0.6f, fx + hw * 0.07f, hy)
            close()
        }
        drawPath(flame, Brush.verticalGradient(listOf(Color(0xFFFFE08A), Color(0xFFFF8A3C), Color(0xFFC2371B)), startY = hy - fh, endY = hy))
    }
    for (i in 0 until 8) {
        val p = (clock * 0.25f + i * 0.13f) % 1f
        glow(Offset(hx + sin(i * 2f + clock) * hw * 0.2f, hy - hh * 0.3f - p * h * 0.28f), 6f, Color(0xFFFFB35C), 0.8f * (1f - p))
    }

    // Hanging lantern
    val sway = sin(clock * 1.3f) * 8f
    val lx = w * 0.54f + sway
    val ly = h * 0.24f
    drawLine(Color(0xFF2A1D16), Offset(w * 0.54f, 0f), Offset(lx, ly - 12f), 2f)
    drawRoundRect(Color(0xFF3A281C), Offset(lx - 11f, ly - 12f), Size(22f, 30f), CornerRadius(5f, 5f))
    glow(Offset(lx, ly + 3f), w * 0.3f, Color(0xFFFFC27A), 0.28f + 0.05f * flick)
    drawRoundRect(Color(0xFFFFE2A0), Offset(lx - 6f, ly - 6f), Size(12f, 18f), CornerRadius(4f, 4f))

    // Table with an open book
    val tx = w * 0.66f
    val ty = h * 0.8f
    drawRoundRect(Color(0xFF3B2619), Offset(tx - w * 0.24f, ty - 10f), Size(w * 0.48f, 18f), CornerRadius(5f, 5f))
    drawRect(Color(0xFF2A1A11), Offset(tx - w * 0.21f, ty + 8f), Size(10f, h * 0.17f))
    drawRect(Color(0xFF2A1A11), Offset(tx + w * 0.19f, ty + 8f), Size(10f, h * 0.17f))
    val book = Path().apply {
        moveTo(tx - w * 0.1f, ty - 10f); lineTo(tx, ty - 22f); lineTo(tx + w * 0.1f, ty - 10f)
        lineTo(tx, ty - 3f); close()
    }
    drawPath(book, Color(0xFFF0DDB5))
    drawLine(Color(0xFF8A7A5A), Offset(tx, ty - 22f), Offset(tx, ty - 3f), 1.5f)

    // The AI companion: a small cool light that wakes beside the fire.
    val orbP = ease(seg(t, 0.26f, 0.42f))
    val transfer = ease(seg(t, 0.44f, 0.62f))
    val orbPos = Offset(tx, h * 0.55f + sin(clock * 1.6f) * 8f)
    if (orbP > 0f) {
        val pulse = 1f + 0.12f * sin(clock * 3f) + 0.4f * transfer * (1f - seg(t, 0.62f, 0.7f))
        glow(orbPos, 70f * orbP * pulse, Color(0xFF8CF0E4), 0.45f)
        drawCircle(Color(0xFFE8FFFB), 11f * orbP * pulse, orbPos)
    }

    // The searcher comes in from the doorway on the right and passes a finding to the light.
    val enter = ease(seg(t, 0.0f, 0.2f))
    val sx = mixF(w * 1.08f, w * 0.9f, enter)
    val sFeet = h * 0.86f
    val hold = 1f - transfer
    searcher(sx, sFeet, h * 0.0034f, sx * 0.06f, if (t < 0.44f) 1f else hold, Color(0xFF0A0605))
    if (transfer in 0.01f..0.99f) {
        val from = Offset(sx + h * 0.0034f * 11f, sFeet - 52f * h * 0.0034f)
        val p = Offset(mixF(from.x, orbPos.x, transfer), mixF(from.y, orbPos.y, transfer) - sin(transfer * PI.toFloat()) * 40f)
        glow(p, 24f, Color(0xFFFFD27A), 0.9f)
    }

    // Ideas gather round the orb once it has taken the finding...
    val ideas = seg(t, 0.64f, 0.82f)
    val out = seg(t, 0.84f, 1f)
    if (ideas > 0f) {
        for (i in 0 until 6) {
            val a = clock * 0.9f + i * 1.05f
            val r = 34f + 18f * (i % 3)
            glow(Offset(orbPos.x + cos(a) * r, orbPos.y + sin(a) * r * 0.55f), 7f, Color(0xFFBFFFF6), ideas * 0.9f * (1f - out))
        }
        note(Offset(orbPos.x + 60f, orbPos.y - 30f + sin(clock * 2f) * 5f), 16f, 12f, ideas * 0.9f * (1f - out))
        note(Offset(orbPos.x - 64f, orbPos.y - 10f + cos(clock * 2.3f) * 5f), 14f, -10f, ideas * 0.8f * (1f - out))
    }
    // ...and, last of all, rise through the broken roof, on their way to the Capsule.
    if (out > 0f) {
        val roofHole = Offset(w * 0.82f, h * 0.04f)
        glow(roofHole, w * 0.22f, Color(0xFF8CF0E4), 0.28f * out)
        for (i in 0 until 3) {
            val p = ease(seg(out, i * 0.15f, 0.7f + i * 0.15f))
            val from = Offset(orbPos.x + (i - 1) * 40f, orbPos.y - 10f)
            note(Offset(mixF(from.x, roofHole.x, p), mixF(from.y, roofHole.y, p)), 16f, i * 25f - 20f, 1f - p * p)
        }
    }
}

// ---- scene 3: Oasis --------------------------------------------------------------------------------------------

private fun duneY(layer: Int, x: Float, w: Float, h: Float, clock: Float): Float {
    val base = when (layer) {
        0 -> h * 0.5f
        1 -> h * 0.62f
        else -> h * 0.76f
    }
    val amp = when (layer) {
        0 -> h * 0.035f
        1 -> h * 0.045f
        else -> h * 0.03f
    }
    val f = when (layer) {
        0 -> 2.2f
        1 -> 1.7f
        else -> 1.25f
    }
    return base + amp * sin(x / w * f * 2f * PI.toFloat() + layer * 1.7f + clock * 0.02f * (layer + 1))
}

private fun DrawScope.oasisScene(t: Float, clock: Float) {
    val w = size.width
    val h = size.height
    // Golden hour that deepens into the blue dusk of the Oasis theme as the searcher walks on.
    val d = ease(t)
    drawRect(
        Brush.verticalGradient(
            listOf(
                mix(Color(0xFF3A77B8), Color(0xFF1F3262), d),
                mix(Color(0xFFEFB27A), Color(0xFF5A4676), d),
                mix(Color(0xFFF7C68B), Color(0xFFF0A862), d)
            ),
            startY = 0f, endY = h * 0.6f
        )
    )
    stars(seg(t, 0.55f, 1f), clock, h * 0.4f)
    val sun = Offset(w * 0.72f, h * (0.34f + 0.13f * d))
    glow(sun, w * 0.8f, mix(Color(0xFFFFD9A0), Color(0xFFF0A05A), d), 0.55f)
    drawCircle(mix(Color(0xFFFFF3CE), Color(0xFFFFE3B8), d), 28f, sun)

    val layerColors = listOf(
        mix(Color(0xFFE3A56B), Color(0xFFB37140), d),
        mix(Color(0xFFD08A50), Color(0xFF9A6034), d),
        mix(Color(0xFFA8643A), Color(0xFF6E442A), d)
    )
    for (layer in 0..2) {
        val p = Path()
        p.moveTo(0f, h)
        var x = 0f
        while (x <= w + 12f) {
            p.lineTo(x, duneY(layer, x, w, h, clock))
            x += 12f
        }
        p.lineTo(w, h); p.close()
        drawPath(p, layerColors[layer])
        // Light along each ridge
        val ridge = Path()
        x = 0f
        ridge.moveTo(0f, duneY(layer, 0f, w, h, clock))
        while (x <= w + 12f) {
            ridge.lineTo(x, duneY(layer, x, w, h, clock))
            x += 12f
        }
        drawPath(ridge, Color(0xFFFFE6B8).copy(alpha = 0.35f), style = androidx.compose.ui.graphics.drawscope.Stroke(2f))

        if (layer == 1) {
            // The pool and its palms sit on the middle dune.
            val px = w * 0.8f
            val py = duneY(1, px, w, h, clock) + h * 0.012f
            val pr = ease(seg(t, 0.5f, 0.72f)) // the pool and palms come into view as the searcher nears them
            drawOval(Color(0xFF3FB6C4), Offset(px - w * 0.13f * pr, py - h * 0.012f * pr), Size(w * 0.26f * pr, h * 0.034f * pr))
            for (k in 0..3) {
                if (pr < 0.9f) break
                val sx = px - w * 0.1f + ((clock * 14f + k * 40f) % (w * 0.2f))
                drawLine(Color.White.copy(alpha = 0.35f), Offset(sx, py + sin(clock * 2f + k) * 2f), Offset(sx + 14f, py + sin(clock * 2f + k) * 2f), 1.6f, StrokeCap.Round)
            }
            if (pr > 0.02f) {
                palm(px - w * 0.1f, py, h * 0.17f * pr, clock, 0f, 1f)
                palm(px + w * 0.11f, py, h * 0.13f * pr, clock, 1.3f, -1f)
            }
        }
    }

    // Wind streaks and blowing sand
    for (i in 0 until 9) {
        val x = ((i * 97f + clock * (150f + i * 18f)) % (w + 260f)) - 130f
        val y = h * (0.22f + 0.055f * i) + sin(clock + i) * 6f
        val len = 70f + (i % 3) * 30f
        drawLine(Color.White.copy(alpha = 0.22f), Offset(x, y), Offset(x + len, y - 4f), 2f, StrokeCap.Round)
    }
    for (i in 0 until 26) {
        val x = ((i * 53f + clock * (90f + (i % 5) * 25f)) % (w + 40f)) - 20f
        val y = duneY(2, x, w, h, clock) - 6f - (i % 4) * 8f
        drawCircle(Color(0xFFF7D9A5).copy(alpha = 0.5f), 1.6f, Offset(x, y))
    }

    // The searcher walks the near dune toward the water, leaving footprints.
    val walk = seg(t, 0.02f, 0.94f)
    val startX = -w * 0.04f
    val endX = w * 0.66f
    val sx = mixF(startX, endX, walk)
    var fx = startX + 20f
    while (fx < sx - 24f) {
        drawOval(Color(0xFF7A4A2A).copy(alpha = 0.35f), Offset(fx, duneY(2, fx, w, h, clock) + 6f), Size(7f, 3f))
        fx += 34f
    }
    searcher(sx, duneY(2, sx, w, h, clock) + 8f, h * 0.0034f, sx * 0.06f, 0.4f + 0.6f * d, Color(0xFF3A2218))
}

private fun DrawScope.palm(x: Float, y: Float, height: Float, clock: Float, phase: Float, lean: Float) {
    val sway = sin(clock * 1.1f + phase) * 5f
    val top = Offset(x + lean * height * 0.18f + sway, y - height)
    val trunk = Path().apply {
        moveTo(x - 5f, y)
        quadraticBezierTo(x + lean * height * 0.02f, y - height * 0.5f, top.x - 3f, top.y)
        lineTo(top.x + 3f, top.y)
        quadraticBezierTo(x + lean * height * 0.02f + 6f, y - height * 0.5f, x + 5f, y)
        close()
    }
    drawPath(trunk, Color(0xFF5A3B22))
    for (i in 0 until 7) {
        val a = (-PI.toFloat() * 0.95f) + i * (PI.toFloat() * 0.9f / 6f) + sin(clock * 1.4f + i + phase) * 0.05f
        val len = height * 0.55f
        val end = Offset(top.x + cos(a) * len, top.y + sin(a) * len * 0.55f + len * 0.35f)
        val frond = Path().apply {
            moveTo(top.x, top.y)
            quadraticBezierTo(top.x + cos(a) * len * 0.6f, top.y - len * 0.25f, end.x, end.y)
        }
        drawPath(frond, Color(0xFF2F7A4B), style = androidx.compose.ui.graphics.drawscope.Stroke(4f, cap = StrokeCap.Round))
    }
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun IntroScenePreview() {
    IntroScene(
        kind = SceneKind.CAPSULE,
        progress = { 0.6f },
        clock = { 2f }
    )
}

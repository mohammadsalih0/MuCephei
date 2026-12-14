package com.mucephei.app.ui.intro

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.foundation.background
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp
import com.mucephei.app.theme.HandwritingTypography
import com.mucephei.app.theme.glassCard
import com.mucephei.app.ui.components.glassAccent
import kotlin.math.PI
import kotlin.math.sin

private fun seg(t: Float, a: Float, b: Float) = ((t - a) / (b - a)).coerceIn(0f, 1f)
private fun ease(x: Float) = x * x * (3f - 2f * x)

/**
 * A glass card that shows, with an animated hand, how to swipe. A fingertip touches down on one end of a small
 * track, drags to the other end, lifts, and then drags back. It never takes touches.
 */
@Composable
fun SwipeHandHint(
    visible: Boolean,
    title: String,
    subtitle: String,
    leftLabel: String,
    rightLabel: String,
    trackLabel: String,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(420)) + slideInVertically(tween(420)) { it / 2 },
        exit = fadeOut(tween(320)) + slideOutVertically(tween(320)) { it / 2 },
        modifier = modifier
    ) {
        val accent = glassAccent()
        val infinite = rememberInfiniteTransition(label = "handHint")
        val cycle by infinite.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(4200, easing = LinearEasing), RepeatMode.Restart),
            label = "cycle"
        )
        Column(
            modifier = Modifier
                .widthIn(max = 340.dp)
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.78f), RoundedCornerShape(26.dp))
                .glassCard(cornerRadius = 26.dp, emphasis = 1.0f)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(title, style = HandwritingTypography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                subtitle,
                style = HandwritingTypography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.Top, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Rounded.ChevronLeft, null, tint = accent, modifier = Modifier.padding(top = 26.dp).size(26.dp))
                Box(modifier = Modifier.weight(1f).height(96.dp)) {
                    Canvas(modifier = Modifier.fillMaxSize()) { drawSwipe(cycle, accent) }
                    Text(
                        text = trackLabel,
                        style = HandwritingTypography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                        modifier = Modifier.align(Alignment.TopCenter).padding(top = 30.dp)
                    )
                }
                Icon(Icons.Rounded.ChevronRight, null, tint = accent, modifier = Modifier.padding(top = 26.dp).size(26.dp))
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(leftLabel, style = HandwritingTypography.labelMedium, color = accent)
                Text(rightLabel, style = HandwritingTypography.labelMedium, color = accent)
            }
        }
    }
}

private fun DrawScope.drawSwipe(cycle: Float, accent: Color) {
    val dp = density
    val trackTop = 22f * dp
    val trackH = 34f * dp
    val cy = trackTop + trackH / 2f
    // The track: a miniature of the thing being swiped.
    drawRoundRect(Color.White.copy(alpha = 0.10f), Offset(0f, trackTop), Size(size.width, trackH), CornerRadius(trackH / 2, trackH / 2))
    drawRoundRect(
        Color.White.copy(alpha = 0.24f), Offset(0f, trackTop), Size(size.width, trackH),
        CornerRadius(trackH / 2, trackH / 2), style = Stroke(1f * dp)
    )

    // Two drags per cycle: right to left first, then back.
    val toLeft = cycle < 0.5f
    val lu = (cycle * 2f) % 1f
    val v = ease(seg(lu, 0.14f, 0.8f))
    val pad = 26f * dp
    val from = if (toLeft) size.width - pad else pad
    val to = if (toLeft) pad else size.width - pad
    val x = from + (to - from) * v
    val alpha = seg(lu, 0f, 0.1f) * (1f - seg(lu, 0.88f, 1f))

    // Trail left behind the fingertip.
    drawLine(accent.copy(alpha = 0.45f * alpha), Offset(from, cy), Offset(x, cy), 4f * dp, StrokeCap.Round)
    // Touch-down ripple.
    val r = seg(lu, 0.02f, 0.22f)
    if (r > 0f && r < 1f) drawCircle(accent.copy(alpha = 0.6f * (1f - r)), (10f + 16f * r) * dp, Offset(from, cy))
    // A soft press shadow under the fingertip while it is down.
    drawCircle(accent.copy(alpha = 0.35f * alpha), 11f * dp, Offset(x, cy))

    val tilt = (if (toLeft) -9f else 9f) * sin(v * PI.toFloat())
    hand(Offset(x, cy), dp, tilt, alpha)
}

/** A hand with the index finger out, pointing up, its fingertip at [tip]. */
private fun DrawScope.hand(tip: Offset, dp: Float, tilt: Float, alpha: Float) {
    if (alpha <= 0f) return
    val fill = Color.White.copy(alpha = 0.95f * alpha)
    val line = Color(0xFF2A2030).copy(alpha = 0.35f * alpha)
    fun shape(topLeft: Offset, size: Size, radius: Float) {
        drawRoundRect(fill, topLeft, size, CornerRadius(radius, radius))
        drawRoundRect(line, topLeft, size, CornerRadius(radius, radius), style = Stroke(1.2f * dp))
    }
    rotate(tilt, pivot = tip) {
        // Palm and the three folded fingers
        shape(Offset(tip.x - 14f * dp, tip.y + 20f * dp), Size(30f * dp, 28f * dp), 11f * dp)
        for (i in 0..2) {
            val kx = tip.x - 6f * dp + i * 8f * dp
            drawLine(line, Offset(kx, tip.y + 22f * dp), Offset(kx, tip.y + 30f * dp), 1.2f * dp, StrokeCap.Round)
        }
        // Thumb
        rotate(-35f, pivot = Offset(tip.x - 12f * dp, tip.y + 34f * dp)) {
            shape(Offset(tip.x - 21f * dp, tip.y + 24f * dp), Size(9f * dp, 20f * dp), 4.5f * dp)
        }
        // Index finger
        shape(Offset(tip.x - 5f * dp, tip.y - 1f * dp), Size(10f * dp, 32f * dp), 5f * dp)
    }
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun SwipeHandHintPreview() {
    SwipeHandHint(
        visible = true,
        title = "Preview",
        subtitle = "Preview",
        leftLabel = "Preview",
        rightLabel = "Preview",
        trackLabel = "Preview"
    )
}

package com.mucephei.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.mucephei.app.theme.HandwritingTypography
import com.mucephei.app.theme.glassCard

/**
 * A small floating card that shows, with a looping animation, how to swipe. It draws over the app
 * but never takes touches, so the screen underneath stays fully usable while it is visible.
 *
 * The track in the middle is a miniature of the thing to swipe (the screen, or the address bar); a
 * glowing dot sweeps along it between the two destination labels.
 */
@Composable
fun GestureHint(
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
        val infinite = rememberInfiniteTransition(label = "hint")
        // 0 -> 1 -> 0: the dot sweeps across and back.
        val sweep by infinite.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(1500, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "sweep"
        )
        val pulse by infinite.animateFloat(
            initialValue = 0.45f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(750), RepeatMode.Reverse),
            label = "pulse"
        )
        val shape = RoundedCornerShape(26.dp)
        Column(
            modifier = Modifier
                .widthIn(max = 320.dp)
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.88f), shape)
                .glassCard(cornerRadius = 26.dp, emphasis = 1.0f)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = title,
                style = HandwritingTypography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = HandwritingTypography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
            )
            Spacer(modifier = Modifier.height(12.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    Icons.Rounded.ChevronLeft,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier
                        .size(26.dp)
                        .alpha(if (sweep < 0.5f) 1f else pulse * 0.6f)
                )
                BoxWithConstraints(
                    modifier = Modifier
                        .weight(1f)
                        .height(34.dp)
                        .background(Color.White.copy(alpha = 0.10f), CircleShape)
                        .border(1.dp, Color.White.copy(alpha = 0.22f), CircleShape),
                    contentAlignment = Alignment.CenterStart
                ) {
                    val density = LocalDensity.current
                    val dot = 24.dp
                    val travel = maxWidth - dot - 8.dp
                    Text(
                        text = trackLabel,
                        style = HandwritingTypography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                        modifier = Modifier.align(Alignment.Center)
                    )
                    Box(
                        modifier = Modifier
                            .offset(x = 4.dp + travel * sweep)
                            .size(dot)
                            .background(accent.copy(alpha = 0.30f), CircleShape)
                            .padding(5.dp)
                            .background(accent, CircleShape)
                    )
                    @Suppress("UNUSED_VARIABLE")
                    val keepDensity = density
                }
                Icon(
                    Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier
                        .size(26.dp)
                        .alpha(if (sweep >= 0.5f) 1f else pulse * 0.6f)
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(leftLabel, style = HandwritingTypography.labelMedium, color = accent)
                Text(rightLabel, style = HandwritingTypography.labelMedium, color = accent)
            }
        }
    }
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun GestureHintPreview() {
    GestureHint(
        visible = true,
        title = "Preview",
        subtitle = "Preview",
        leftLabel = "Preview",
        rightLabel = "Preview",
        trackLabel = "Preview"
    )
}

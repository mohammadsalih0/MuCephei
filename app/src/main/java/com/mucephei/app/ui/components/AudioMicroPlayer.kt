package com.mucephei.app.ui.components

import kotlin.math.exp
import androidx.compose.ui.graphics.lerp
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem as Media3Item
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.mucephei.app.data.model.MediaItem
import com.mucephei.app.theme.HandwritingTypography
import com.mucephei.app.theme.LocalGlassTheme
import com.mucephei.app.theme.glassPill
import kotlinx.coroutines.delay
import java.util.Random
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.sin

private const val WAVE_BARS = 56

/**
 * Inline voice-note player: play/pause, a waveform that fills as the clip plays, tap-to-seek and
 * elapsed / total time. The ExoPlayer is created lazily on first play so scrolling the feed stays
 * smooth.
 *
 * The bar heights are a decorative shape derived from the clip id (the app doesn't decode audio
 * amplitudes), so each clip has a stable, distinct look; progress and seeking are real.
 */
@Composable
fun AudioMicroPlayer(
    mediaItem: MediaItem,
    modifier: Modifier = Modifier,
    backgroundColor: Color = MaterialTheme.colorScheme.surfaceVariant,
    accentColor: Color = MaterialTheme.colorScheme.primary
) {
    val context = LocalContext.current
    val glass = LocalGlassTheme.current
    var isPlaying by remember { mutableStateOf(false) }
    var exoPlayer by remember { mutableStateOf<ExoPlayer?>(null) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var totalMs by remember { mutableLongStateOf((mediaItem.metadata.durationSec ?: 0L) * 1000L) }

    val bars = remember(mediaItem.id) { waveformBars(mediaItem.id, WAVE_BARS) }
    val iconTint = if (accentColor.luminance() > 0.5f) Color.Black else Color.White

    DisposableEffect(mediaItem.uri) {
        onDispose {
            exoPlayer?.release()
            exoPlayer = null
        }
    }

    LaunchedEffect(isPlaying, exoPlayer) {
        while (isPlaying) {
            exoPlayer?.let { p ->
                positionMs = p.currentPosition
                if (p.duration > 0) totalMs = p.duration
            }
            delay(100)
        }
    }

    fun togglePlayback() {
        if (isPlaying) {
            exoPlayer?.pause()
            isPlaying = false
            return
        }
        var player = exoPlayer
        if (player == null) {
            val created = ExoPlayer.Builder(context).build()
            try {
                created.setMediaItem(Media3Item.fromUri(Uri.parse(mediaItem.uri)))
                created.prepare()
                created.addListener(object : Player.Listener {
                    override fun onIsPlayingChanged(playing: Boolean) {
                        isPlaying = playing
                    }

                    override fun onPlaybackStateChanged(playbackState: Int) {
                        if (playbackState == Player.STATE_ENDED) {
                            created.seekTo(0)
                            created.pause()
                            isPlaying = false
                            positionMs = 0L
                        }
                    }
                })
            } catch (e: Exception) {
                e.printStackTrace()
            }
            exoPlayer = created
            player = created
        }
        player.play()
        isPlaying = true
    }

    val shape = RoundedCornerShape(22.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (glass.enabled) {
                    Modifier.glassPill(cornerRadius = 22.dp, emphasis = 0.3f, tint = accentColor)
                } else {
                    Modifier
                        .clip(shape)
                        .background(accentColor.copy(alpha = 0.08f))
                        .border(1.dp, accentColor.copy(alpha = 0.20f), shape)
                }
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Bare play/pause glyph: no disc, so the waveform is the hero.
        IconButton(
            onClick = { togglePlayback() },
            modifier = Modifier.size(40.dp)
        ) {
            Icon(
                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = if (isPlaying) "Pause" else "Play",
                tint = accentColor,
                modifier = Modifier.size(32.dp)
            )
        }

        val progress = if (totalMs > 0) (positionMs.toFloat() / totalMs).coerceIn(0f, 1f) else 0f
        val idleColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.22f)
        val endColor = if (glass.enabled) glass.glowSecondaryColor else lerp(accentColor, Color.White, 0.35f)

        Canvas(
            modifier = Modifier
                .weight(1f)
                .height(36.dp)
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        val p = exoPlayer
                        if (p != null && totalMs > 0) {
                            val fraction = (offset.x / size.width).coerceIn(0f, 1f)
                            val target = (fraction * totalMs).toLong()
                            p.seekTo(target)
                            positionMs = target
                        }
                    }
                }
        ) {
            val n = bars.size
            val step = size.width / n
            val barWidth = step * 0.42f
            val minHeight = 3.dp.toPx()
            val cy = size.height / 2f
            for (i in 0 until n) {
                val t = (i + 0.5f) / n
                // While playing, bars near the playhead swell a little, so the wave seems to "carry" it.
                val bump = if (isPlaying) 0.55f * exp(-((t - progress) * (t - progress)) / 0.004f) else 0f
                val h = (max(minHeight, bars[i] * size.height) * (1f + bump)).coerceAtMost(size.height)
                val x = i * step + step / 2f
                drawLine(
                    color = if (t <= progress) lerp(accentColor, endColor, t) else idleColor,
                    start = Offset(x, cy - h / 2f),
                    end = Offset(x, cy + h / 2f),
                    strokeWidth = barWidth,
                    cap = StrokeCap.Round
                )
            }
            if (progress > 0f || isPlaying) {
                val px = progress * size.width
                drawCircle(accentColor.copy(alpha = 0.25f), radius = 9.dp.toPx(), center = Offset(px, cy))
                drawCircle(Color.White, radius = 4.dp.toPx(), center = Offset(px, cy))
            }
        }

        Spacer(modifier = Modifier.width(2.dp))

        Text(
            text = formatDuration(if (isPlaying || positionMs > 0) positionMs / 1000 else totalMs / 1000),
            style = HandwritingTypography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
        )
    }
}

/** Stable pseudo-waveform: the same clip id always gives the same bars, shaped like speech. */
private fun waveformBars(seed: String, count: Int): FloatArray {
    val random = Random(seed.hashCode().toLong())
    return FloatArray(count) { i ->
        val envelope = 0.45f + 0.55f * sin(PI * (i + 1) / (count + 1)).toFloat()
        (0.22f + 0.78f * random.nextFloat()) * envelope
    }
}

private fun formatDuration(seconds: Long): String {
    val mins = seconds / 60
    val secs = seconds % 60
    return String.format("%d:%02d", mins, secs)
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun AudioMicroPlayerPreview() {
    AudioMicroPlayer(
        mediaItem = MediaItem(
            type = com.mucephei.app.data.model.MediaItemType.AUDIO,
            uri = ""
        )
    )
}


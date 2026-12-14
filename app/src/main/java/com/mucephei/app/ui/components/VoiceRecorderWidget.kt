package com.mucephei.app.ui.components

import com.mucephei.app.theme.glassPill
import com.mucephei.app.theme.glassCard
import com.mucephei.app.theme.LocalGlassTheme
import androidx.compose.material.icons.rounded.Close
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.clickable
import android.media.MediaRecorder
import android.os.Build
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.mucephei.app.data.model.MediaItem
import com.mucephei.app.data.model.MediaItemType
import com.mucephei.app.data.model.MediaMetadata
import com.mucephei.app.theme.HandwritingTypography
import kotlinx.coroutines.delay
import java.io.File

/**
 * Interactive Voice Recorder Widget:
 * - Highest quality audio recording (192kbps AAC, 44.1kHz)
 * - Live animated waveform bars
 * - Elapsed recording time counter
 * - Stop & Save button saving audio directly to local note storage
 * - Supports external stop callback (`onStopReady`) so the main screen mic button can toggle stop/save.
 */
@Composable
fun VoiceRecorderWidget(
    onRecordingComplete: (MediaItem) -> Unit,
    onCancel: () -> Unit,
    onStopReady: ((() -> Unit) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var isRecording by remember { mutableStateOf(true) }
    var secondsElapsed by remember { mutableIntStateOf(0) }
    var outputFile by remember { mutableStateOf<File?>(null) }
    var mediaRecorder by remember { mutableStateOf<MediaRecorder?>(null) }

    val primaryColor = MaterialTheme.colorScheme.primary

    val transition = rememberInfiniteTransition(label = "record_pulse")
    val pulse by transition.animateFloat(
        initialValue = 0.55f, targetValue = 1.0f,
        animationSpec = infiniteRepeatable(tween(750, easing = LinearEasing), RepeatMode.Reverse), label = "pulse"
    )
    // Live microphone level -> scrolling waveform (real amplitude, not a canned animation)
    var levels by remember { mutableStateOf(List(WAVE_LEVELS) { 0f }) }
    // Timer effect
    LaunchedEffect(isRecording) {
        while (isRecording) {
            delay(1000L)
            secondsElapsed++
        }
    }

    // Initialize MediaRecorder at highest audio quality
    LaunchedEffect(Unit) {
        try {
            val audioDir = File(context.filesDir, "mucephi_audio").apply { mkdirs() }
            val file = File(audioDir, "rec_${System.currentTimeMillis()}.m4a")
            outputFile = file

            val recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioEncodingBitRate(192000)
                setAudioSamplingRate(44100)
                setOutputFile(file.absolutePath)
                prepare()
                start()
            }
            mediaRecorder = recorder
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            try {
                mediaRecorder?.stop()
                mediaRecorder?.release()
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    LaunchedEffect(mediaRecorder, isRecording) {
        val rec = mediaRecorder ?: return@LaunchedEffect
        while (isRecording) {
            val amp = try { rec.maxAmplitude } catch (e: Exception) { 0 }
            val level = kotlin.math.sqrt((amp / 32767f).coerceIn(0f, 1f))
            levels = levels.drop(1) + level
            delay(70L)
        }
    }

    fun discard() {
        if (!isRecording) return
        isRecording = false
        try {
            mediaRecorder?.stop()
            mediaRecorder?.release()
        } catch (e: Exception) {
            e.printStackTrace()
        }
        mediaRecorder = null
        try {
            outputFile?.delete()
        } catch (e: Exception) {
            e.printStackTrace()
        }
        onCancel()
    }

    fun stopAndSave() {
        if (!isRecording) return
        isRecording = false
        try {
            mediaRecorder?.stop()
            mediaRecorder?.release()
            mediaRecorder = null
        } catch (e: Exception) {
            e.printStackTrace()
        }

        val file = outputFile
        val uriStr = if (file != null && file.exists()) file.absolutePath else "asset:///sample_audio.mp3"
        val originalName = file?.name ?: "voice_note.m4a"
        val item = MediaItem(
            type = MediaItemType.AUDIO,
            uri = uriStr,
            metadata = MediaMetadata(
                title = originalName,
                durationSec = secondsElapsed.toLong().coerceAtLeast(1L),
                fileName = originalName,
                mimeType = "audio/mp4"
            )
        )
        onRecordingComplete(item)
    }

    LaunchedEffect(Unit) {
        onStopReady?.invoke { stopAndSave() }
    }

    val glass = LocalGlassTheme.current
    val recordRed = Color(0xFFFF5A5F)
    val accent = glassAccent()
    val paneShape = RoundedCornerShape(28.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (glass.enabled) {
                    Modifier.glassCard(cornerRadius = 28.dp, emphasis = 0.9f, tint = recordRed)
                } else {
                    Modifier
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f), paneShape)
                        .border(1.5.dp, primaryColor.copy(alpha = 0.4f), paneShape)
                }
            )
            .clip(paneShape)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Pulsing record light
        Box(modifier = Modifier.size(34.dp), contentAlignment = Alignment.Center) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .graphicsLayer(scaleX = pulse, scaleY = pulse, alpha = 0.30f * pulse)
                    .background(recordRed, CircleShape)
            )
            Box(modifier = Modifier.size(13.dp).background(recordRed, CircleShape))
        }
        Column {
            Text(
                text = formatTime(secondsElapsed),
                style = HandwritingTypography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "Recording",
                style = HandwritingTypography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
            )
        }
        LiveWaveform(
            levels = levels,
            start = accent,
            end = recordRed,
            modifier = Modifier
                .weight(1f)
                .height(40.dp)
        )
        // Discard
        Box(
            modifier = Modifier
                .size(40.dp)
                .then(
                    if (glass.enabled) Modifier.glassPill(cornerRadius = 20.dp, emphasis = 0.3f)
                    else Modifier.background(MaterialTheme.colorScheme.surfaceVariant, CircleShape)
                )
                .clip(CircleShape)
                .clickable { discard() },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "Discard recording",
                tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f),
                modifier = Modifier.size(18.dp)
            )
        }
        // Stop & save
        Box(
            modifier = Modifier
                .size(46.dp)
                .background(recordRed, CircleShape)
                .border(1.dp, Color.White.copy(alpha = 0.4f), CircleShape)
                .clip(CircleShape)
                .clickable { stopAndSave() },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Stop,
                contentDescription = "Stop & Save",
                tint = Color.White,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

private const val WAVE_LEVELS = 34


/** Scrolling live waveform: newest level on the right, gradient from [start] to [end]. */
@Composable
internal fun LiveWaveform(
    levels: List<Float>,
    start: Color,
    end: Color,
    modifier: Modifier = Modifier
) {
    androidx.compose.foundation.Canvas(modifier = modifier) {
        val n = levels.size
        if (n == 0) return@Canvas
        val step = size.width / n
        val barWidth = step * 0.46f
        val minHeight = 3.dp.toPx()
        val cy = size.height / 2f
        for (i in 0 until n) {
            val t = (i + 0.5f) / n
            val h = kotlin.math.max(minHeight, levels[i] * size.height)
            val x = i * step + step / 2f
            drawLine(
                color = androidx.compose.ui.graphics.lerp(start, end, t).copy(alpha = 0.35f + 0.65f * t),
                start = androidx.compose.ui.geometry.Offset(x, cy - h / 2f),
                end = androidx.compose.ui.geometry.Offset(x, cy + h / 2f),
                strokeWidth = barWidth,
                cap = androidx.compose.ui.graphics.StrokeCap.Round
            )
        }
    }
}

private fun formatTime(seconds: Int): String {
    val m = seconds / 60
    val s = seconds % 60
    return String.format("%02d:%02d", m, s)
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun VoiceRecorderWidgetPreview() {
    VoiceRecorderWidget(onRecordingComplete = {}, onCancel = {})
}


@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun LiveWaveformPreview() {
    LiveWaveform(
        levels = listOf(0.2f, 0.6f, 0.9f, 0.4f, 0.7f, 0.3f),
        start = androidx.compose.ui.graphics.Color(0xFFE8A25C),
        end = androidx.compose.ui.graphics.Color(0xFFE8A25C)
    )
}

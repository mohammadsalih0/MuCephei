package com.mucephei.app.ui.components

import androidx.compose.ui.graphics.Color
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Done
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.mucephei.app.data.model.MediaItem
import com.mucephei.app.theme.HandwritingTypography
import com.mucephei.app.util.AudioUtils
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Dialog for transcribing an attached audio file:
 * - If a transcript was saved during recording, provides a 1-tap "Insert Saved Transcript" button.
 * - If a cloud transcription model is enabled in Settings, provides "Transcribe with <model>".
 * - Otherwise, plays the audio recording with MediaPlayer controls and provides "Start Live Voice Dictation".
 */
@Composable
fun AttachedAudioTranscribeDialog(
    mediaItem: MediaItem,
    onTextSegment: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var mediaPlayer by remember { mutableStateOf<MediaPlayer?>(null) }
    var isPlaying by remember { mutableStateOf(value = false) }
    var isDictating by remember { mutableStateOf(value = false) }
    var statusText by remember { mutableStateOf(value = "Audio ready") }

    val primaryColor = MaterialTheme.colorScheme.primary
    val savedTranscript = mediaItem.metadata.transcript

    LaunchedEffect(mediaItem) {
        if (savedTranscript.isNullOrBlank()) {
            try {
                val player = MediaPlayer().apply {
                    val uri = if (mediaItem.uri.startsWith("/")) {
                        Uri.fromFile(File(mediaItem.uri))
                    } else {
                        Uri.parse(mediaItem.uri)
                    }
                    setDataSource(context, uri)
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build(),
                    )
                    prepare()
                    start()
                    isPlaying = true
                    setOnCompletionListener {
                        isPlaying = false
                    }
                }
                mediaPlayer = player
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            try {
                mediaPlayer?.stop()
                mediaPlayer?.release()
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    fun togglePlayPause() {
        val player = mediaPlayer ?: return
        try {
            isPlaying = if (player.isPlaying) {
                player.pause()
                false
            } else {
                player.start()
                true
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    val accent = glassAccent()
    val accent2 = glassAccent2()

    GlassDialog(
        title = "Transcribe audio",
        subtitle = mediaItem.metadata.title ?: mediaItem.metadata.fileName ?: "audio_attachment.m4a",
        icon = Icons.Rounded.RecordVoiceOver,
        onDismiss = onDismiss,
        footer = {
            GlassButton(text = "Close", onClick = onDismiss, modifier = Modifier.weight(1f), filled = true)
        }
    ) {
        Text(
            text = statusText,
            style = HandwritingTypography.labelMedium,
            color = accent
        )

        // Cloud model (switched on in Settings > Voice transcription): shown with every other option.
        val cloudProblem = remember { com.mucephei.app.ai.CloudTranscription.problem(context) }
        if (com.mucephei.app.ai.CloudTranscription.enabled(context)) {
            val cloudEngine = com.mucephei.app.ai.CloudTranscription.engine(context)
            GlassSection(
                title = "Cloud model",
                icon = Icons.Rounded.Mic,
                description = if (cloudProblem == null) "${cloudEngine.label} transcribes the recording. The audio is sent to that provider."
                else cloudProblem
            ) {
                GlassButton(
                    text = "Transcribe with ${cloudEngine.label}",
                    icon = Icons.Rounded.Mic,
                    filled = true,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        if (cloudProblem != null) {
                            statusText = cloudProblem
                        } else coroutineScope.launch {
                            statusText = "Preparing the audio\u2026"
                            try {
                                val audioUri = if (mediaItem.uri.startsWith("/")) Uri.fromFile(File(mediaItem.uri)) else Uri.parse(mediaItem.uri)
                                val floats = withContext(kotlinx.coroutines.Dispatchers.IO) { AudioUtils.decodeAudioToFloatArray(context, audioUri) }
                                val text = com.mucephei.app.ai.CloudTranscription.transcribe(context, floats) { done, total ->
                                    statusText = "Transcribing with ${cloudEngine.label}\u2026 (${(done + 1).coerceAtMost(total)}/$total)"
                                }
                                if (text.isNotBlank()) {
                                    onTextSegment(text)
                                    onDismiss()
                                } else {
                                    statusText = "The cloud model returned no text."
                                }
                            } catch (e: kotlinx.coroutines.CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                statusText = "Error: ${e.localizedMessage}"
                            }
                        }
                    }
                )
            }
        }

        if (!savedTranscript.isNullOrBlank()) {
            // Instant 1-tap insertion of the transcript saved while recording
            GlassSection(
                title = "Saved transcript",
                icon = Icons.Rounded.Done,
                description = "Found with this audio note."
            ) {
                Text(
                    text = savedTranscript,
                    style = HandwritingTypography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
                    maxLines = 8,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                )
                GlassButton(
                    text = "Insert saved transcript",
                    icon = Icons.Rounded.Done,
                    filled = true,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        onTextSegment(savedTranscript)
                        onDismiss()
                    }
                )
            }
        } else {
            GlassSection(
                title = "Listen",
                icon = Icons.Rounded.PlayArrow,
                description = "Play the recording, and dictate what you hear."
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.White.copy(alpha = 0.07f))
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                ) {
                    IconButton(onClick = { togglePlayPause() }) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (isPlaying) "Pause" else "Play",
                            tint = accent,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                    Text(
                        text = if (isPlaying) "Playing the recording..." else "Paused",
                        style = HandwritingTypography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f)
                    )
                }
                if (isDictating) {
                    VoiceTranscribeWidget(
                        onTextSegment = { segment -> onTextSegment(segment) },
                        onTranscriptionComplete = { isDictating = false },
                        onCancel = { isDictating = false },
                    )
                } else {
                    GlassButton(
                        text = "Start live voice dictation",
                        icon = Icons.Rounded.Mic,
                        tint = accent2,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { isDictating = true }
                    )
                }
            }
        }
    }
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun AttachedAudioTranscribeDialogPreview() {
    AttachedAudioTranscribeDialog(
        mediaItem = MediaItem(
            type = com.mucephei.app.data.model.MediaItemType.AUDIO,
            uri = ""
        ),
        onTextSegment = {},
        onDismiss = {}
    )
}


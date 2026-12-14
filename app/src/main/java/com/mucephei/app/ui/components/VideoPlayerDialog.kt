package com.mucephei.app.ui.components

import android.content.Context
import android.content.Intent
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Build
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.content.FileProvider
import androidx.media3.common.MediaItem as Media3Item
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.mucephei.app.data.model.MediaItem
import com.mucephei.app.theme.HandwritingTypography
import com.mucephei.app.theme.glassGlow
import kotlinx.coroutines.delay
import java.io.File

/**
 * Immersive glass video player.
 *
 * The app behind it is blurred (Android 12+), the video sits in a softly glowing frame, and the
 * controls float in a glass pane: scrubber, play / pause / replay, mute, playback speed, share and,
 * when [onRemove] is given, remove-from-note. Tap the video to show or hide the controls; they hide
 * themselves while playing.
 */
@Composable
fun VideoPlayerDialog(
    mediaItem: MediaItem,
    onDismiss: () -> Unit,
    onRemove: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val glow = glassAccent()
    val glow2 = glassAccent2()

    val player = remember(mediaItem.uri) {
        ExoPlayer.Builder(context).build().apply {
            try {
                val uri = if (mediaItem.uri.startsWith("/")) Uri.fromFile(File(mediaItem.uri)) else Uri.parse(mediaItem.uri)
                setMediaItem(Media3Item.fromUri(uri))
                prepare()
                playWhenReady = true
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    var isPlaying by remember { mutableStateOf(true) }
    var ended by remember { mutableStateOf(false) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var aspect by remember { mutableFloatStateOf(16f / 9f) }
    var muted by remember { mutableStateOf(false) }
    var speedIndex by remember { mutableStateOf(0) }
    var controlsVisible by remember { mutableStateOf(true) }
    var scrubbing by remember { mutableStateOf(false) }
    var scrubFraction by remember { mutableFloatStateOf(0f) }
    var confirmRemove by remember { mutableStateOf(false) }
    val speeds = listOf(1f, 1.5f, 2f, 0.5f)

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
                if (playing) ended = false
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) {
                    ended = true
                    isPlaying = false
                    controlsVisible = true
                }
                if (playbackState == Player.STATE_READY && player.duration > 0) durationMs = player.duration
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                    aspect = (videoSize.width * videoSize.pixelWidthHeightRatio) / videoSize.height
                }
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }

    LaunchedEffect(player) {
        while (true) {
            if (!scrubbing) positionMs = player.currentPosition
            if (player.duration > 0) durationMs = player.duration
            delay(if (isPlaying) 120L else 400L)
        }
    }

    LaunchedEffect(controlsVisible, isPlaying, scrubbing) {
        if (controlsVisible && isPlaying && !scrubbing) {
            delay(3500L)
            controlsVisible = false
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        com.mucephei.app.util.HideStatusBarInDialog()
        val view = LocalView.current
        val blurSupported = remember {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                context.getSystemService(WindowManager::class.java)?.isCrossWindowBlurEnabled == true
        }
        SideEffect {
            (view.parent as? DialogWindowProvider)?.window?.let { w ->
                w.setBackgroundDrawable(ColorDrawable(android.graphics.Color.TRANSPARENT))
                w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                if (blurSupported && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    w.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                    val lp = w.attributes
                    lp.blurBehindRadius = 48
                    w.attributes = lp
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = if (blurSupported) 0.42f else 0.94f))
        ) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !mediaItem.metadata.thumbnailUri.isNullOrBlank()) {
                AsyncImage(
                    model = mediaItem.metadata.thumbnailUri,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .blur(72.dp, BlurredEdgeTreatment.Unbounded)
                        .alpha(0.35f)
                )
            }

            // The video, in a softly glowing frame.
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .aspectRatio(aspect.coerceIn(0.4f, 2.6f))
                    .glassGlow(cornerRadius = 8.dp, color = glow, blur = 30.dp, dy = 10.dp, alpha = 0.40f)
                    .border(1.dp, Color.White.copy(alpha = 0.20f), RoundedCornerShape(8.dp))
            ) {
                AndroidView(
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            this.player = player
                            useController = false
                            setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
                // Tap target above the video surface.
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { controlsVisible = !controlsVisible }
                )
            }

            AnimatedVisibility(
                visible = controlsVisible,
                enter = fadeIn() + slideInVertically { -it / 2 },
                exit = fadeOut() + slideOutVertically { -it / 2 },
                modifier = Modifier.align(Alignment.TopCenter)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ViewerRoundButton(Icons.Rounded.Close, "Close", glow, glow2, onDismiss)
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        Text(
                            text = mediaItem.metadata.title ?: mediaItem.metadata.fileName ?: "Video",
                            style = HandwritingTypography.labelLarge,
                            color = Color.White,
                            maxLines = 1,
                            modifier = Modifier
                                .viewerGlass(18.dp, glow, glow2)
                                .padding(horizontal = 14.dp, vertical = 7.dp)
                        )
                    }
                    Spacer(modifier = Modifier.size(44.dp))
                }
            }

            AnimatedVisibility(
                visible = controlsVisible,
                enter = fadeIn() + slideInVertically { it / 2 },
                exit = fadeOut() + slideOutVertically { it / 2 },
                modifier = Modifier.align(Alignment.BottomCenter)
            ) {
                Column(
                    modifier = Modifier
                        .navigationBarsPadding()
                        .padding(horizontal = 14.dp)
                        .padding(bottom = 18.dp)
                        .fillMaxWidth()
                        .viewerGlass(30.dp, glow, glow2)
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    val fraction = if (scrubbing) scrubFraction
                    else if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
                    Slider(
                        value = fraction,
                        onValueChange = {
                            scrubbing = true
                            scrubFraction = it
                            positionMs = (it * durationMs).toLong()
                        },
                        onValueChangeFinished = {
                            player.seekTo((scrubFraction * durationMs).toLong())
                            scrubbing = false
                            ended = false
                        },
                        colors = SliderDefaults.colors(
                            thumbColor = Color.White,
                            activeTrackColor = glow,
                            inactiveTrackColor = Color.White.copy(alpha = 0.25f)
                        )
                    )
                    Row(modifier = Modifier.fillMaxWidth()) {
                        Text(formatVideoTime(positionMs), style = HandwritingTypography.labelMedium, color = Color.White.copy(alpha = 0.85f))
                        Spacer(modifier = Modifier.weight(1f))
                        Text(formatVideoTime(durationMs), style = HandwritingTypography.labelMedium, color = Color.White.copy(alpha = 0.85f))
                    }
                    Spacer(modifier = Modifier.size(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        ViewerRoundButton(
                            icon = if (muted) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp,
                            description = if (muted) "Unmute" else "Mute",
                            glow = glow,
                            glow2 = glow2
                        ) {
                            muted = !muted
                            player.volume = if (muted) 0f else 1f
                        }
                        Text(
                            text = if (speeds[speedIndex] == 1f) "1x" else "${speeds[speedIndex]}x",
                            style = HandwritingTypography.labelLarge,
                            color = Color.White,
                            modifier = Modifier
                                .viewerGlass(18.dp, glow, glow2)
                                .clip(RoundedCornerShape(18.dp))
                                .clickable {
                                    speedIndex = (speedIndex + 1) % speeds.size
                                    player.setPlaybackSpeed(speeds[speedIndex])
                                }
                                .padding(horizontal = 16.dp, vertical = 10.dp)
                        )
                        // Main play / pause / replay control
                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .background(glow.copy(alpha = 0.85f), CircleShape)
                                .border(1.dp, Color.White.copy(alpha = 0.4f), CircleShape)
                                .clip(CircleShape)
                                .clickable {
                                    when {
                                        ended -> {
                                            player.seekTo(0)
                                            player.play()
                                            ended = false
                                        }
                                        isPlaying -> player.pause()
                                        else -> player.play()
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = when {
                                    ended -> Icons.Rounded.Replay
                                    isPlaying -> Icons.Rounded.Pause
                                    else -> Icons.Rounded.PlayArrow
                                },
                                contentDescription = "Play or pause",
                                tint = Color.White,
                                modifier = Modifier.size(34.dp)
                            )
                        }
                        ViewerRoundButton(Icons.Rounded.IosShare, "Share", glow, glow2) { shareVideo(context, mediaItem) }
                        if (onRemove != null) {
                            ViewerRoundButton(Icons.Rounded.RemoveCircleOutline, "Remove from note", glow, glow2) {
                                confirmRemove = true
                            }
                        } else {
                            Spacer(modifier = Modifier.size(44.dp))
                        }
                    }
                }
            }
        }

        if (confirmRemove) {
            GlassConfirmDialog(
                title = "Remove from note?",
                message = "The video is detached from this note. The file itself is not deleted.",
                confirmLabel = "Remove",
                onConfirm = {
                    confirmRemove = false
                    onRemove?.invoke()
                },
                onDismiss = { confirmRemove = false }
            )
        }
    }
}

private fun formatVideoTime(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    return String.format("%d:%02d", total / 60, total % 60)
}

private fun shareVideo(context: Context, media: MediaItem) {
    try {
        val file = File(media.uri)
        val uri = if (file.exists()) {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        } else {
            Uri.parse(media.uri)
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "video/*"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share video"))
    } catch (e: Exception) {
        e.printStackTrace()
        Toast.makeText(context, "Couldn't share this video", Toast.LENGTH_SHORT).show()
    }
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun VideoPlayerDialogPreview() {
    VideoPlayerDialog(
        mediaItem = com.mucephei.app.data.model.MediaItem(type = com.mucephei.app.data.model.MediaItemType.PHOTO, uri = ""),
        onDismiss = {}
    )
}

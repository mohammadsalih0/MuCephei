package com.mucephei.app.ui.components

import com.mucephei.app.theme.glassPill
import com.mucephei.app.theme.glassCard
import com.mucephei.app.theme.LocalGlassTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.height
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Done
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.mucephei.app.data.model.MediaItem
import com.mucephei.app.data.model.MediaItemType
import com.mucephei.app.data.model.MediaMetadata
import com.mucephei.app.theme.HandwritingTypography
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

data class TranscribeLanguage(
    val code: String,
    val label: String,
)

val availableLanguages = listOf(
    TranscribeLanguage("auto", "🌐 Auto"),
    TranscribeLanguage("ar", "🇸🇦 العربية"),
    TranscribeLanguage("en-US", "🇺🇸 English"),
    TranscribeLanguage("es-ES", "🇪🇸 Español"),
    TranscribeLanguage("fr-FR", "🇫🇷 Français"),
    TranscribeLanguage("de-DE", "🇩🇪 Deutsch"),
    TranscribeLanguage("zh-CN", "🇨🇳 中文"),
    TranscribeLanguage("hi-IN", "🇮🇳 हिन्दी"),
)

/**
 * Interactive Voice Transcribe Widget:
 * - Uses SpeechRecognizer for real-time live speech-to-text transcription.
 * - Enforces explicit language preference via EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE
 *   so transcription matches the chosen language regardless of phone keyboard settings.
 */
@Composable
fun VoiceTranscribeWidget(
    onTextSegment: (String) -> Unit,
    onTranscriptionComplete: (MediaItem) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    var isRecording by remember { mutableStateOf(value = true) }
    var secondsElapsed by remember { mutableIntStateOf(0) }
    var statusText by remember { mutableStateOf(value = "Listening for speech...") }

    var selectedLanguage by remember { mutableStateOf(availableLanguages[0]) }
    var isLanguageMenuExpanded by remember { mutableStateOf(value = false) }

    var speechRecognizer by remember { mutableStateOf<SpeechRecognizer?>(null) }
    var currentUtteranceText by remember { mutableStateOf(value = "") }
    var totalTranscribedText by remember { mutableStateOf(value = "") }

    val primaryColor = MaterialTheme.colorScheme.primary

    val transition = rememberInfiniteTransition(label = "transcribe_pulse")
    val pulse by transition.animateFloat(
        initialValue = 0.55f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(tween(750, easing = LinearEasing), RepeatMode.Reverse),
        label = "tpulse",
    )
    // Speech level reported by the recogniser -> scrolling waveform
    var rmsLevel by remember { mutableStateOf(0f) }
    var levels by remember { mutableStateOf(List(WAVE_LEVELS_T) { 0f }) }
    LaunchedEffect(isRecording) {
        while (isRecording) {
            levels = levels.drop(1) + rmsLevel
            delay(70.milliseconds)
        }
    }
    // Timer effect
    LaunchedEffect(isRecording) {
        while (isRecording) {
            delay(1.seconds)
            secondsElapsed++
        }
    }

    fun createRecognizerIntent(lang: TranscribeLanguage): Intent {
        return Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            val langTag = if (lang.code == "auto") Locale.getDefault().toLanguageTag() else lang.code
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, langTag)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, langTag)
            putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, true)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
            // Use the on-device speech pack whenever it exists, so dictation also works without a connection.
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            if (lang.code == "auto") {
                putExtra("android.speech.extra.ENABLE_LANGUAGE_SWITCH", true)
            }
        }
    }

    fun safeStartListening(recognizer: SpeechRecognizer?, lang: TranscribeLanguage) {
        if ((!isRecording) || (recognizer == null)) return
        try {
            recognizer.startListening(createRecognizerIntent(lang))
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    // Initialize SpeechRecognizer
    LaunchedEffect(selectedLanguage) {
        if (SpeechRecognizer.isRecognitionAvailable(context)) {
            speechRecognizer?.stopListening()
            speechRecognizer?.destroy()

            val recognizer = SpeechRecognizer.createSpeechRecognizer(context)
            speechRecognizer = recognizer
            var hardErrors = 0

            val listener = object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    if (isRecording) statusText = "Listening (${selectedLanguage.label})..."
                }

                override fun onBeginningOfSpeech() {
                    if (isRecording) statusText = "Transcribing live..."
                }

                override fun onRmsChanged(rmsdB: Float) {
                    rmsLevel = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                }

                override fun onBufferReceived(buffer: ByteArray?) {}

                override fun onEndOfSpeech() {
                    if (isRecording) statusText = "Processing speech..."
                }

                override fun onError(error: Int) {
                    if (!isRecording) return
                    // "No speech" and "no match" are normal pauses; anything else means the speech pack or
                    // connection is the problem, and retrying forever in silence just looks broken.
                    val hard = error == SpeechRecognizer.ERROR_NETWORK ||
                        error == SpeechRecognizer.ERROR_NETWORK_TIMEOUT ||
                        error == SpeechRecognizer.ERROR_SERVER ||
                        error == 11 /* ERROR_SERVER_DISCONNECTED */ ||
                        error == 12 /* ERROR_LANGUAGE_NOT_SUPPORTED */ ||
                        error == 13 /* ERROR_LANGUAGE_UNAVAILABLE */
                    if (!hard) {
                        hardErrors = 0
                        statusText = "Listening..."
                        coroutineScope.launch {
                            delay(300.milliseconds)
                            if (isRecording) safeStartListening(speechRecognizer, selectedLanguage)
                        }
                        return
                    }
                    hardErrors++
                    if (hardErrors == 1 && android.os.Build.VERSION.SDK_INT >= 33) {
                        // Ask Android to fetch this language's offline pack; it keeps working offline afterwards.
                        try {
                            speechRecognizer?.triggerModelDownload(createRecognizerIntent(selectedLanguage))
                            statusText = "Downloading the ${selectedLanguage.label} offline speech pack\u2026"
                        } catch (e: Exception) {
                            statusText = "${selectedLanguage.label} needs an internet connection or its offline speech pack"
                        }
                    } else {
                        statusText = "${selectedLanguage.label} dictation is unavailable offline. Install its pack in " +
                            "Settings > Google > Voice > Offline speech recognition."
                    }
                    if (hardErrors < 4) {
                        coroutineScope.launch {
                            delay(1500.milliseconds)
                            if (isRecording) safeStartListening(speechRecognizer, selectedLanguage)
                        }
                    }
                }

                override fun onResults(results: Bundle?) {
                    hardErrors = 0
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    if (!matches.isNullOrEmpty()) {
                        val fullText = matches[0]
                        if (fullText.isNotBlank()) {
                            val diff = if (fullText.startsWith(currentUtteranceText)) {
                                fullText.substring(currentUtteranceText.length)
                            } else {
                                " $fullText"
                            }
                            if (diff.isNotBlank()) {
                                totalTranscribedText += diff
                                onTextSegment(diff)
                            }
                        }
                    }
                    currentUtteranceText = ""
                    if (isRecording) {
                        coroutineScope.launch {
                            delay(200.milliseconds)
                            if (isRecording) {
                                safeStartListening(speechRecognizer, selectedLanguage)
                            }
                        }
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    if (!matches.isNullOrEmpty()) {
                        val fullText = matches[0]
                        if (fullText.isNotBlank() && (fullText != currentUtteranceText)) {
                            val diff = if (fullText.startsWith(currentUtteranceText)) {
                                fullText.substring(currentUtteranceText.length)
                            } else {
                                " $fullText"
                            }
                            if (diff.isNotBlank()) {
                                currentUtteranceText = fullText
                                totalTranscribedText += diff
                                onTextSegment(diff)
                            }
                        }
                    }
                }

                override fun onEvent(eventType: Int, params: Bundle?) {}
            }
            recognizer.setRecognitionListener(listener)

            safeStartListening(recognizer, selectedLanguage)
        } else {
            statusText = "Speech engine unavailable"
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            try {
                speechRecognizer?.stopListening()
                speechRecognizer?.destroy()
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    fun stopAndSave() {
        if (!isRecording) return
        isRecording = false

        try {
            speechRecognizer?.stopListening()
            speechRecognizer?.destroy()
            speechRecognizer = null
        } catch (e: Exception) {
            e.printStackTrace()
        }

        val timestamp = System.currentTimeMillis()
        val dummyItem = MediaItem(
            type = MediaItemType.AUDIO,
            uri = "transcribe_$timestamp",
            metadata = MediaMetadata(
                title = "transcribe_$timestamp.m4a",
                durationSec = secondsElapsed.toLong().coerceAtLeast(1L),
                fileName = "transcribe_$timestamp.m4a",
                mimeType = "audio/mp4",
                transcript = totalTranscribedText.ifBlank { null },
            ),
        )
        onTranscriptionComplete(dummyItem)
    }

    fun cancelRecording() {
        if (!isRecording) return
        isRecording = false
        try {
            speechRecognizer?.stopListening()
            speechRecognizer?.destroy()
            speechRecognizer = null
        } catch (e: Exception) {
            e.printStackTrace()
        }
        onCancel()
    }

    val glass = LocalGlassTheme.current
    val accent = glassAccent()
    val liveRed = Color(0xFFFF5A5F)
    val paneShape = RoundedCornerShape(28.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (glass.enabled) {
                    Modifier.glassCard(cornerRadius = 28.dp, emphasis = 0.9f, tint = accent)
                } else {
                    Modifier
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.90f), paneShape)
                        .border(1.5.dp, primaryColor.copy(alpha = 0.4f), paneShape)
                }
            )
            .clip(paneShape)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Cancel
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .then(
                        if (glass.enabled) Modifier.glassPill(cornerRadius = 20.dp, emphasis = 0.3f)
                        else Modifier.background(MaterialTheme.colorScheme.surfaceVariant, CircleShape)
                    )
                    .clip(CircleShape)
                    .clickable { cancelRecording() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Cancel",
                    tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f),
                    modifier = Modifier.size(18.dp),
                )
            }
            // Pulsing live light
            Box(modifier = Modifier.size(30.dp), contentAlignment = Alignment.Center) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .graphicsLayer(scaleX = pulse, scaleY = pulse, alpha = 0.30f * pulse)
                        .background(liveRed, CircleShape),
                )
                Box(modifier = Modifier.size(11.dp).background(liveRed, CircleShape))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = statusText,
                    style = HandwritingTypography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                )
                Text(
                    text = formatTime(secondsElapsed),
                    style = HandwritingTypography.labelMedium,
                    color = accent,
                )
            }
            // Done
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .background(accent.copy(alpha = 0.88f), RoundedCornerShape(22.dp))
                    .border(1.dp, Color.White.copy(alpha = 0.4f), RoundedCornerShape(22.dp))
                    .clip(RoundedCornerShape(22.dp))
                    .clickable { stopAndSave() }
                    .padding(horizontal = 16.dp, vertical = 11.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Done,
                    contentDescription = "Done Transcribing",
                    tint = Color.White,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Done", style = HandwritingTypography.titleSmall, color = Color.White)
            }
        }

        // Live level + language
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            LiveWaveform(
                levels = levels,
                start = accent,
                end = liveRed,
                modifier = Modifier
                    .weight(1f)
                    .height(34.dp),
            )
            Box {
                Row(
                    modifier = Modifier
                        .then(
                            if (glass.enabled) Modifier.glassPill(cornerRadius = 16.dp, emphasis = 0.3f, tint = accent)
                            else Modifier.background(primaryColor.copy(alpha = 0.15f), RoundedCornerShape(16.dp))
                        )
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { isLanguageMenuExpanded = true }
                        .padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = selectedLanguage.label,
                        style = HandwritingTypography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Icon(
                        imageVector = Icons.Rounded.ArrowDropDown,
                        contentDescription = "Select Language",
                        tint = accent,
                        modifier = Modifier.size(20.dp),
                    )
                }
                DropdownMenu(
                    expanded = isLanguageMenuExpanded,
                    onDismissRequest = { isLanguageMenuExpanded = false },
                ) {
                    availableLanguages.forEach { lang ->
                        DropdownMenuItem(
                            text = { Text(lang.label, style = HandwritingTypography.labelMedium) },
                            onClick = {
                                selectedLanguage = lang
                                isLanguageMenuExpanded = false
                            },
                        )
                    }
                }
            }
        }

        // What is being heard right now
        if (currentUtteranceText.isNotBlank()) {
            Text(
                text = currentUtteranceText.trim(),
                style = HandwritingTypography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f),
                maxLines = 2,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.White.copy(alpha = 0.07f))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            )
        }
    }
}

private const val WAVE_LEVELS_T = 40

private fun formatTime(seconds: Int): String {
    val m = seconds / 60
    val s = seconds % 60
    return String.format(Locale.getDefault(), "%02d:%02d", m, s)
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun VoiceTranscribeWidgetPreview() {
    VoiceTranscribeWidget(onTextSegment = {}, onTranscriptionComplete = {}, onCancel = {})
}


package com.mucephei.app.ui.components

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.mucephei.app.MuCepheiApplication
import com.mucephei.app.ai.Brainstorm
import com.mucephei.app.ai.InterestTagStore
import com.mucephei.app.ai.ModelManager
import com.mucephei.app.ai.ModelOperation
import com.mucephei.app.ai.generateAwait
import com.mucephei.app.data.model.MediaItem
import com.mucephei.app.data.repository.NoteRepository
import com.mucephei.app.theme.HandwritingTypography
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private enum class Phase { SETUP, WORKING, RESULT }

/**
 * Brainstorm: the AI writes ideas that connect the user's interest tags, optionally with free-to-use pictures,
 * and the finished session is saved as a note in the "Brainstorming" folder.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BrainstormDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val app = context.applicationContext as MuCepheiApplication
    val repository = app.repository

    val allTags = remember { InterestTagStore.topInterests(context, 14) }
    val chosen = remember { mutableStateListOf<String>().apply { addAll(allTags.take(6)) } }
    var focus by remember { mutableStateOf("") }
    var withImages by remember { mutableStateOf(true) }
    var phase by remember { mutableStateOf(Phase.SETUP) }
    var status by remember { mutableStateOf("") }
    var text by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var images by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    var saved by remember { mutableStateOf(false) }
    var job by remember { mutableStateOf<Job?>(null) }

    fun run() {
        val topics = chosen.toList()
        if (topics.isEmpty() && focus.isBlank()) return
        error = null; saved = false; text = ""; body = ""; images = emptyList()
        phase = Phase.WORKING
        job = scope.launch {
            try {
                status = "Loading the AI model\u2026"
                var engine = ModelManager.activeEngine
                if (engine == null) {
                    val prefs = context.getSharedPreferences("haven_ai_prefs", android.content.Context.MODE_PRIVATE)
                    withContext(Dispatchers.IO) {
                        val path = prefs.getString("model_path", null)
                        ModelOperation(context).loadModel(if (!path.isNullOrBlank()) File(path) else null)
                    }
                    engine = ModelManager.activeEngine
                }
                if (engine == null) {
                    error = "No AI model is loaded. Choose one in Haven, or connect a cloud model in Settings > AI model."
                    phase = Phase.SETUP
                    return@launch
                }
                status = "Brainstorming\u2026"
                val reply = engine.generateAwait(Brainstorm.prompt(topics.ifEmpty { listOf(focus.trim()) }, focus)) { text = it }
                if (reply.startsWith("Error")) throw IllegalStateException(reply.removePrefix("Error:").trim())
                text = reply
                val fetched = if (withImages) {
                    Brainstorm.fetchImages(topics.ifEmpty { listOf(focus.trim()) }, repository.mediaDirectory, max = 3) { status = it }
                } else emptyList()
                images = fetched.map { it.item }
                body = Brainstorm.assemble(reply, fetched)
                phase = Phase.RESULT
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.localizedMessage ?: "Something went wrong."
                phase = Phase.SETUP
            }
        }
    }

    fun save() {
        if (saved || body.isBlank()) return
        scope.launch {
            // Must finish even if the dialog is closed right away.
            withContext(NonCancellable) {
                repository.saveBrainstormNote(
                    title = Brainstorm.titleOf(body).ifBlank { "Brainstorm" },
                    body = body,
                    media = images,
                    tags = listOf("brainstorm")
                )
            }
            saved = true
            Toast.makeText(context, "Saved in \u201C${NoteRepository.BRAINSTORM_FOLDER}\u201D", Toast.LENGTH_SHORT).show()
        }
    }

    GlassDialog(
        title = "Brainstorm",
        subtitle = when (phase) {
            Phase.SETUP -> "Ideas built from what you care about"
            Phase.WORKING -> status
            Phase.RESULT -> if (saved) "Saved in ${NoteRepository.BRAINSTORM_FOLDER}" else "Ready to save"
        },
        icon = Icons.Rounded.Lightbulb,
        onDismiss = { job?.cancel(); onDismiss() },
        footer = {
            when (phase) {
                Phase.SETUP -> {
                    GlassButton(text = "Close", onClick = onDismiss, modifier = Modifier.weight(1f))
                    GlassButton(
                        text = "Start",
                        onClick = { run() },
                        enabled = chosen.isNotEmpty() || focus.isNotBlank(),
                        modifier = Modifier.weight(1f),
                        filled = true
                    )
                }
                Phase.WORKING -> GlassButton(
                    text = "Stop",
                    onClick = { job?.cancel(); phase = Phase.SETUP },
                    modifier = Modifier.weight(1f)
                )
                Phase.RESULT -> {
                    GlassButton(text = "Another round", onClick = { run() }, modifier = Modifier.weight(1f))
                    GlassButton(
                        text = if (saved) "Done" else "Save",
                        onClick = { if (saved) onDismiss() else save() },
                        modifier = Modifier.weight(1f),
                        filled = true
                    )
                }
            }
        }
    ) {
        error?.let {
            Text(it, style = HandwritingTypography.bodyMedium, color = MaterialTheme.colorScheme.error)
        }
        when (phase) {
            Phase.SETUP -> {
                if (allTags.isEmpty()) {
                    Text(
                        text = "No interest tags yet. Turn on \u201CGenerate interest tags\u201D in Settings > AI personalization and " +
                            "tap Generate now, or type a topic below.",
                        style = HandwritingTypography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f)
                    )
                } else {
                    GlassSection(title = "Start from", icon = Icons.Rounded.Lightbulb, description = "Tap to include or leave out") {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            allTags.forEach { tag ->
                                GlassChip(
                                    text = tag,
                                    selected = tag in chosen,
                                    onClick = { if (tag in chosen) chosen.remove(tag) else chosen.add(tag) }
                                )
                            }
                        }
                    }
                }
                GlassTextField(value = focus, onValueChange = { focus = it }, label = "Focus on (optional)")
                GlassSwitchRow(
                    title = "Add free-to-use pictures",
                    subtitle = "Public-domain images from Wikimedia Commons. The tag words are sent to Wikimedia to search.",
                    checked = withImages,
                    onCheckedChange = { withImages = it }
                )
            }
            Phase.WORKING -> {
                if (text.isNotBlank()) {
                    MarkdownText(text = text, modifier = Modifier.fillMaxWidth())
                }
            }
            Phase.RESULT -> MarkdownText(text = body, media = images, modifier = Modifier.fillMaxWidth())
        }
    }
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun BrainstormDialogPreview() {
    BrainstormDialog(
        onDismiss = {}
    )
}

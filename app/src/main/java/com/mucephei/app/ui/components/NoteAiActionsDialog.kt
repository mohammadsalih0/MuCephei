package com.mucephei.app.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.FactCheck
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Notes
import androidx.compose.material.icons.rounded.Sell
import androidx.compose.material.icons.rounded.Spellcheck
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Title
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.mucephei.app.ai.NoteAiAction
import com.mucephei.app.ai.NoteAiApplyKind
import com.mucephei.app.ai.NoteAiException
import com.mucephei.app.ai.NoteAiOutput
import com.mucephei.app.ai.NoteAiRunner
import com.mucephei.app.ai.websearch.WebSearchSettings
import com.mucephei.app.data.model.Note
import com.mucephei.app.theme.HandwritingTypography
import com.mucephei.app.theme.glassPill
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Sends text to Haven and brings Haven to the front. Provided by the pager; null elsewhere. */
val LocalSendToHaven = androidx.compose.runtime.staticCompositionLocalOf<((String) -> Unit)?> { null }

/** What the host screen should do with an accepted AI result. */
sealed interface NoteAiApply {
    data class ReplaceBody(val text: String) : NoteAiApply
    data class AppendBody(val text: String) : NoteAiApply
    data class SetTitle(val text: String) : NoteAiApply
    data class AddTags(val tagsByNote: Map<String, List<String>>) : NoteAiApply
    data class SaveAsNewNote(val title: String, val body: String) : NoteAiApply
    /** Note details only: put the text where the typing cursor is. */
    data class InsertAtCursor(val text: String) : NoteAiApply
}

private fun NoteAiAction.icon(): ImageVector = when (this) {
    NoteAiAction.SUMMARIZE -> Icons.Rounded.Notes
    NoteAiAction.ELABORATE -> Icons.Rounded.UnfoldMore
    NoteAiAction.GRAMMAR -> Icons.Rounded.Spellcheck
    NoteAiAction.FACT_CHECK -> Icons.Rounded.FactCheck
    NoteAiAction.TAGS -> Icons.Rounded.Sell
    NoteAiAction.ACTION_ITEMS -> Icons.Rounded.Checklist
    NoteAiAction.TITLE -> Icons.Rounded.Title
    NoteAiAction.SIMPLIFY -> Icons.Rounded.Lightbulb
    NoteAiAction.POLISH -> Icons.Rounded.Brush
    NoteAiAction.CUSTOM -> Icons.Rounded.AutoAwesome
}

private const val PROMPTS_KEY = "custom_prompts"
private const val PROMPT_SEP = "\u001F"

private fun loadRecentPrompts(context: Context): List<String> =
    context.getSharedPreferences("haven_ai_prefs", Context.MODE_PRIVATE).getString(PROMPTS_KEY, "")
        .orEmpty().split(PROMPT_SEP).filter { it.isNotBlank() }

private fun rememberPrompt(context: Context, prompt: String): List<String> {
    val updated = (listOf(prompt.trim()) + loadRecentPrompts(context)).distinct().take(5)
    context.getSharedPreferences("haven_ai_prefs", Context.MODE_PRIVATE).edit()
        .putString(PROMPTS_KEY, updated.joinToString(PROMPT_SEP)).apply()
    return updated
}

/**
 * The "AI Actions" glass dialog: pick an enhancement, watch it stream in, then apply, copy or go back.
 * Works on one note (every action) or on several (the actions that make sense across notes).
 */
@Composable
fun NoteAiActionsDialog(
    notes: List<Note>,
    scopeLabel: String,
    onApply: (NoteAiApply) -> Unit,
    onDismiss: () -> Unit,
    /** Note details only: draw an image with a cloud model, or paste a copied one, into the attachments. */
    onGenerateImage: (() -> Unit)? = null,
    onPasteImage: (() -> Unit)? = null,
    /** Note details only: offer "Append at cursor" on a result. */
    allowInsertAtCursor: Boolean = false
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val accent = glassAccent()
    val multi = notes.size > 1

    var selected by remember { mutableStateOf<NoteAiAction?>(null) }
    var running by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var partial by remember { mutableStateOf("") }
    var output by remember { mutableStateOf<NoteAiOutput?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var job by remember { mutableStateOf<Job?>(null) }
    var customText by remember { mutableStateOf("") }
    var recentPrompts by remember { mutableStateOf(loadRecentPrompts(context)) }

    // Cancelling the coroutine alone does not stop a model that is already generating, and the next action would
    // then run on top of it. So a run that is cut short also stops the engine (it reloads when needed).
    fun cancelRun() {
        if (running) com.mucephei.app.ai.ModelManager.stopGeneration()
        job?.cancel()
        job = null
    }

    fun start(action: NoteAiAction, customPrompt: String? = null) {
        if (action == NoteAiAction.CUSTOM && !customPrompt.isNullOrBlank()) recentPrompts = rememberPrompt(context, customPrompt)
        selected = action
        running = true
        output = null
        error = null
        partial = ""
        status = "Starting\u2026"
        job = scope.launch {
            try {
                output = NoteAiRunner.run(
                    context = context,
                    action = action,
                    notes = notes,
                    onStatus = { status = it },
                    onPartial = { partial = it },
                    customPrompt = customPrompt
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: NoteAiException) {
                error = e.message
            } catch (e: Exception) {
                e.printStackTrace()
                error = "Something went wrong: ${e.localizedMessage ?: "unknown error"}"
            } finally {
                running = false
                status = ""
            }
        }
    }

    fun stop() {
        cancelRun()
        running = false
        status = ""
        // A half-finished rewrite must never be offered as the replacement for the whole note.
        if (partial.isNotBlank() && selected?.applyKind != NoteAiApplyKind.REPLACE_BODY) output = NoteAiOutput(partial.trimEnd() + " [Stopped]")
        else selected = null
    }

    fun back() {
        cancelRun()
        running = false
        selected = null
        output = null
        error = null
        partial = ""
    }

    fun copy(text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("AI result", text))
        Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
    }

    val action = selected
    if (action == null) {
        GlassDialog(
            title = "AI Actions",
            subtitle = scopeLabel,
            icon = AppIcons.Sparkles,
            onDismiss = onDismiss
        ) {
            GlassSection(title = "Your own prompt", icon = Icons.Rounded.AutoAwesome) {
                GlassTextField(
                    value = customText,
                    onValueChange = { customText = it.take(NoteAiRunner.MAX_CUSTOM_PROMPT) },
                    label = if (multi) "What should the AI do with these notes?" else "What should the AI do with this note?",
                    singleLine = false
                )
                recentPrompts.forEach { recent ->
                    Text(
                        text = recent,
                        style = HandwritingTypography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f),
                        maxLines = 2,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { customText = recent }
                            .padding(horizontal = 6.dp, vertical = 5.dp)
                    )
                }
                GlassButton(
                    text = "Run",
                    icon = Icons.Rounded.AutoAwesome,
                    filled = true,
                    enabled = customText.isNotBlank(),
                    onClick = { start(NoteAiAction.CUSTOM, customText.trim()) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
            NoteAiAction.values().filter { it != NoteAiAction.CUSTOM }.chunked(2).forEach { rowActions ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    rowActions.forEach { a ->
                        val enabled = !multi || a.multiNote
                        GlassChoiceTile(
                            title = a.label,
                            subtitle = a.hint,
                            selected = false,
                            onClick = {
                                if (enabled) start(a)
                                else Toast.makeText(context, "Select a single note to use \u201C${a.label}\u201D", Toast.LENGTH_SHORT).show()
                            },
                            leading = { Icon(a.icon(), contentDescription = null, tint = accent, modifier = Modifier.size(20.dp)) },
                            modifier = Modifier
                                .weight(1f)
                                .alpha(if (enabled) 1f else 0.4f)
                        )
                    }
                    if (rowActions.size == 1) Spacer(modifier = Modifier.weight(1f))
                }
            }
            if (onGenerateImage != null || onPasteImage != null) {
                GlassSection(title = "Images", icon = Icons.Rounded.AutoAwesome) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        if (onGenerateImage != null) {
                            GlassButton(
                                text = "Generate\u2026",
                                icon = Icons.Rounded.AutoAwesome,
                                onClick = {
                                    onGenerateImage()
                                    onDismiss()
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (onPasteImage != null) {
                            GlassButton(
                                text = "Paste image",
                                icon = Icons.Rounded.ContentCopy,
                                onClick = {
                                    onPasteImage()
                                    onDismiss()
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
            var showRemote by remember { mutableStateOf(false) }
            var sourceLabel by remember { mutableStateOf(com.mucephei.app.ai.RemoteAi.sourceLabel(context)) }
            GlassSection(title = "AI source", icon = Icons.Rounded.AutoAwesome) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = sourceLabel,
                        style = HandwritingTypography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    GlassButton(text = "Change", onClick = { showRemote = true })
                }
            }
            if (showRemote) {
                RemoteAiDialog(onDismiss = {
                    showRemote = false
                    sourceLabel = com.mucephei.app.ai.RemoteAi.sourceLabel(context)
                })
            }
            GlassSection(title = "Fact-check", icon = Icons.Rounded.FactCheck) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "Also search the web while fact-checking. Part of the note is sent to a search service when this is on.",
                        style = HandwritingTypography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f),
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    WebSearchToggle(scope = WebSearchSettings.SCOPE_NOTE_ACTIONS)
                }
            }
        }
        return
    }

    val result = output
    val shown = result?.text ?: partial
    val sendToHaven = LocalSendToHaven.current
    val linkOpener = LocalLinkOpener.current

    // Tags can be switched off one by one before they are added (single note only).
    var chosenTags by remember(result) { mutableStateOf(result?.tags?.values?.flatten()?.toSet() ?: emptySet()) }
    val singleTags = if (!multi && action == NoteAiAction.TAGS) result?.tags?.values?.flatten().orEmpty() else emptyList()

    fun searchPhrase(text: String): String {
        val flat = text.replace(Regex("\\s+"), " ").trim()
        val firstSentence = flat.substringBefore(". ").take(180)
        return firstSentence.ifBlank { flat.take(180) }
    }

    GlassDialog(
        title = action.label,
        subtitle = scopeLabel,
        icon = action.icon(),
        onDismiss = {
            cancelRun()
            onDismiss()
        },
        footer = {
            if (running) {
                GlassButton(text = "Stop", icon = Icons.Rounded.Stop, onClick = ::stop, modifier = Modifier.weight(1f))
            } else {
                GlassButton(text = "Back", icon = Icons.AutoMirrored.Rounded.ArrowBack, onClick = ::back, modifier = Modifier.weight(1f))
                if (result != null && result.text.isNotBlank()) {
                    val label: String
                    val apply: NoteAiApply
                    when {
                        action.applyKind == NoteAiApplyKind.ADD_TAGS -> {
                            val map = if (multi) result.tags
                            else result.tags.mapValues { (_, v) -> v.filter { it in chosenTags } }
                            val count = map.values.sumOf { it.size }
                            label = if (multi) "Apply tags" else "Add $count tag${if (count == 1) "" else "s"}"
                            apply = NoteAiApply.AddTags(map)
                        }
                        multi -> {
                            label = "Save as note"
                            apply = NoteAiApply.SaveAsNewNote("${action.label} \u00B7 ${notes.size} notes", result.text)
                        }
                        action.applyKind == NoteAiApplyKind.REPLACE_BODY -> {
                            label = "Replace text"
                            apply = NoteAiApply.ReplaceBody(result.text)
                        }
                        action.applyKind == NoteAiApplyKind.SET_TITLE -> {
                            label = "Use title"
                            apply = NoteAiApply.SetTitle(result.text)
                        }
                        else -> {
                            label = "Add to note"
                            apply = NoteAiApply.AppendBody(result.text)
                        }
                    }
                    GlassButton(
                        text = label,
                        filled = true,
                        enabled = apply !is NoteAiApply.AddTags || apply.tagsByNote.values.any { it.isNotEmpty() },
                        onClick = {
                            onApply(apply)
                            onDismiss()
                        },
                        modifier = Modifier.weight(1.6f)
                    )
                }
            }
        }
    ) {
        if (running) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = accent)
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = status,
                    style = HandwritingTypography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                )
            }
        }
        error?.let {
            Text(text = it, style = HandwritingTypography.bodyMedium, color = Color(0xFFFF7A70))
        }
        if (!running && result != null && result.notice.isNotBlank()) {
            Text(
                text = result.notice,
                style = HandwritingTypography.labelMedium,
                color = Color(0xFFFFB454)
            )
        }
        if (singleTags.isNotEmpty() && !running) {
            Text(
                text = "Tap a tag to leave it out",
                style = HandwritingTypography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
            )
            singleTags.chunked(3).forEach { rowTags ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    rowTags.forEach { tag ->
                        val on = tag in chosenTags
                        GlassButton(
                            text = "#$tag",
                            filled = on,
                            tint = accent,
                            onClick = { chosenTags = if (on) chosenTags - tag else chosenTags + tag }
                        )
                    }
                }
            }
        } else if (shown.isNotBlank()) {
            MarkdownText(
                text = shown,
                selectable = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .padding(2.dp)
            )
        }

        // What else to do with the result: keep it, look it up, or talk it over with Haven.
        if (!running && result != null && result.text.isNotBlank() && action != NoteAiAction.TAGS) {
            Text(
                text = "More with this",
                style = HandwritingTypography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                GlassButton(
                    text = "Copy",
                    icon = Icons.Rounded.ContentCopy,
                    onClick = { copy(result.text) },
                    modifier = Modifier.weight(1f)
                )
                GlassButton(
                    text = "Search",
                    icon = Icons.Rounded.Search,
                    onClick = {
                        val q = java.net.URLEncoder.encode(searchPhrase(result.text), "UTF-8")
                        openLink(context, linkOpener, "https://www.google.com/search?q=$q")
                        onDismiss()
                    },
                    modifier = Modifier.weight(1f)
                )
                if (sendToHaven != null) {
                    GlassButton(
                        text = "Haven",
                        icon = AppIcons.Sparkles,
                        onClick = {
                            sendToHaven(
                                "Here is some text generated from my note. Let's talk about it.\n\n" + result.text
                            )
                            onDismiss()
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            if (allowInsertAtCursor && !multi && action.applyKind != NoteAiApplyKind.SET_TITLE && action != NoteAiAction.TAGS) {
                GlassButton(
                    text = "Append at cursor",
                    icon = Icons.Rounded.Edit,
                    onClick = {
                        onApply(NoteAiApply.InsertAtCursor(result.text))
                        onDismiss()
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
            // The other way to put it into the note, besides the main button.
            if (!multi && action.applyKind != NoteAiApplyKind.SET_TITLE) {
                val replaceIsMain = action.applyKind == NoteAiApplyKind.REPLACE_BODY
                GlassButton(
                    text = if (replaceIsMain) "Add below the note instead" else "Replace the note text",
                    icon = if (replaceIsMain) Icons.Rounded.Notes else Icons.Rounded.UnfoldMore,
                    onClick = {
                        onApply(
                            if (replaceIsMain) NoteAiApply.AppendBody(result.text)
                            else NoteAiApply.ReplaceBody(result.text)
                        )
                        onDismiss()
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        if (action == NoteAiAction.FACT_CHECK && !running && result != null) {
            Text(
                text = "AI can be wrong. Treat this as a starting point, not a verdict.",
                style = HandwritingTypography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
            )
        }
    }
}

/** Floating "AI Actions" pill; the same glass look as Oasis's floating Ask AI button. */
@Composable
fun AiActionsButton(
    visible: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    label: String = "AI Actions",
    icon: ImageVector = Icons.Rounded.AutoAwesome
) {
    val accent = glassAccent()
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + scaleIn(initialScale = 0.85f),
        exit = fadeOut() + scaleOut(targetScale = 0.85f),
        modifier = modifier
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .height(46.dp)
                // Nearly opaque: text scrolling underneath must not show through the label.
                .floatingBacking(23.dp, alpha = 0.96f)
                .glassPill(cornerRadius = 23.dp, emphasis = 0.9f, tint = accent)
                .clip(RoundedCornerShape(23.dp))
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = if (label.isBlank()) 13.dp else 16.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label.ifBlank { null },
                tint = accent,
                modifier = Modifier.size(20.dp)
            )
            if (label.isNotBlank()) {
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = label,
                    style = HandwritingTypography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun NoteAiActionsDialogPreview() {
    NoteAiActionsDialog(
        notes = listOf(com.mucephei.app.data.model.Note(title = "Preview note", bodyText = "Some placeholder text for the preview.")),
        scopeLabel = "Preview",
        onApply = {},
        onDismiss = {}
    )
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun AiActionsButtonPreview() {
    AiActionsButton(
        visible = true,
        onClick = {}
    )
}

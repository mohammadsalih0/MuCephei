package com.mucephei.app.ui.components

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.mucephei.app.ai.AiPersonalization
import com.mucephei.app.ai.CloudTranscription
import com.mucephei.app.ai.InterestAutoTagger
import com.mucephei.app.ai.InterestTagStore
import com.mucephei.app.ai.RemoteAi
import com.mucephei.app.ai.ToneLevel
import com.mucephei.app.theme.HandwritingTypography

/** Settings for interest tags, tag-aware conversation, and cloud voice transcription. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiPersonalizationSections() {
    val context = LocalContext.current
    val muted = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)

    // ---------------- Interest tags ----------------
    var autoTag by remember { mutableStateOf(AiPersonalization.autoTagEnabled(context)) }
    var tagCount by remember { mutableStateOf(InterestTagStore.count(context)) }
    var topTags by remember { mutableStateOf(InterestTagStore.topInterests(context, 12)) }
    var confirmClear by remember { mutableStateOf(false) }
    var tagsExpanded by remember { mutableStateOf(false) }
    val progress by InterestAutoTagger.progress.collectAsState()
    val cloudReady = remember { RemoteAi.load(context).ready }

    // Refresh the counters when a run finishes.
    androidx.compose.runtime.LaunchedEffect(progress.running, progress.done) {
        tagCount = InterestTagStore.count(context)
        topTags = InterestTagStore.topInterests(context, 12)
    }

    GlassSection(
        title = "Interest tags",
        icon = AppIcons.Sparkles,
        description = "Short phrases about what you seem interested in, written from your notes. They stay on this device; " +
            "with a cloud model, the text of a note is sent to that provider to write its tags."
    ) {
        GlassSwitchRow(
            title = "Generate tags for my notes",
            subtitle = if (cloudReady) "Tags existing notes now, then every new or changed note"
            else "New notes are tagged automatically with a cloud model. With an on-device model, tap Generate now.",
            checked = autoTag,
            onCheckedChange = {
                autoTag = it
                AiPersonalization.setAutoTag(context, it)
                if (it && cloudReady) InterestAutoTagger.startBackfill(context)
            }
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            if (progress.running) {
                GlassButton(text = "Stop", onClick = { InterestAutoTagger.stopBackfill() }, modifier = Modifier.weight(1f))
            } else {
                GlassButton(
                    text = "Generate now",
                    onClick = { InterestAutoTagger.startBackfill(context) },
                    modifier = Modifier.weight(1f),
                    filled = true
                )
            }
            GlassButton(
                text = "Clear tags",
                onClick = { confirmClear = true },
                enabled = tagCount > 0 && !progress.running,
                modifier = Modifier.weight(1f)
            )
        }
        Text(
            text = when {
                progress.running -> "Tagging\u2026 ${progress.done} of ${progress.total}"
                progress.message.isNotBlank() -> progress.message
                else -> "$tagCount notes have tags"
            },
            style = HandwritingTypography.labelMedium,
            color = muted
        )
        if (topTags.isNotEmpty()) {
            // Only the first few tags are shown; the rest are one tap away.
            val collapsedCount = 5
            val canExpand = topTags.size > collapsedCount
            Column(modifier = Modifier.animateContentSize()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    (if (tagsExpanded || !canExpand) topTags else topTags.take(collapsedCount))
                        .forEach { GlassChip(text = it, selected = false, onClick = {}) }
                }
                if (canExpand) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .padding(top = 6.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { tagsExpanded = !tagsExpanded }
                            .padding(horizontal = 4.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = if (tagsExpanded) "Show fewer" else "Show all ${topTags.size}",
                            style = HandwritingTypography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Icon(
                            imageVector = if (tagsExpanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
    if (confirmClear) {
        GlassConfirmDialog(
            title = "Clear all interest tags?",
            message = "The tags will be removed. Your notes are not changed, and tags can be generated again.",
            confirmLabel = "Clear",
            onConfirm = {
                InterestTagStore.clear(context)
                tagCount = 0; topTags = emptyList(); confirmClear = false
            },
            onDismiss = { confirmClear = false }
        )
    }

    // ---------------- Tags shape the conversation ----------------
    var tone by remember { mutableStateOf(AiPersonalization.toneEnabled(context)) }
    var level by remember { mutableStateOf(AiPersonalization.toneLevel(context)) }
    GlassSection(
        title = "Talk in light of my interests",
        icon = AppIcons.Sparkles,
        description = "Applies to every AI feature: Ask AI, Haven, and note actions that write new text. Rewrites such as " +
            "grammar, simplify and polish never use it."
    ) {
        GlassSwitchRow(
            title = "Use my interest tags",
            subtitle = "Lets the AI relate things to what you like",
            checked = tone,
            onCheckedChange = { tone = it; AiPersonalization.setTone(context, it) }
        )
        if (tone) {
            GlassSegmented(
                options = ToneLevel.values().map { it.label },
                selectedIndex = level.ordinal,
                onSelect = { level = ToneLevel.values()[it]; AiPersonalization.setToneLevel(context, level) }
            )
            Text(text = level.hint, style = HandwritingTypography.labelMedium, color = muted)
            if (tagCount == 0) {
                Text(
                    text = "No tags yet, so nothing changes until some are generated.",
                    style = HandwritingTypography.labelMedium,
                    color = muted
                )
            }
        }
    }

    // ---------------- Cloud transcription ----------------
    var cloud by remember { mutableStateOf(CloudTranscription.enabled(context)) }
    var engine by remember { mutableStateOf(CloudTranscription.engine(context)) }
    var model by remember { mutableStateOf(CloudTranscription.model(context, engine)) }
    GlassSection(
        title = "Voice transcription",
        icon = Icons.Rounded.Mic,
        description = "Transcribe recordings with a cloud model instead of (or besides) the on-device one. The audio is sent " +
            "to the provider you choose. Uses the API key saved under Remote AI."
    ) {
        GlassSwitchRow(
            title = "Allow cloud transcription",
            subtitle = "Adds a cloud option when you transcribe a recording",
            checked = cloud,
            onCheckedChange = { cloud = it; CloudTranscription.setEnabled(context, it) }
        )
        if (cloud) {
            val engines = CloudTranscription.Engine.values()
            GlassSegmented(
                options = engines.map { it.label.substringBefore(' ') },
                selectedIndex = engine.ordinal,
                onSelect = {
                    engine = engines[it]
                    CloudTranscription.setEngine(context, engine)
                    model = CloudTranscription.model(context, engine)
                }
            )
            Text(text = engine.note, style = HandwritingTypography.labelMedium, color = muted)
            GlassTextField(
                value = model,
                onValueChange = { model = it; CloudTranscription.setModel(context, engine, it) },
                label = "Model"
            )
            CloudTranscription.problem(context)?.let {
                Text(text = it, style = HandwritingTypography.labelMedium, color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun AiPersonalizationSectionsPreview() {
    AiPersonalizationSections()
}

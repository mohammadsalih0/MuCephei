package com.mucephei.app.ui.dialogs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.Notes
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mucephei.app.theme.HandwritingTypography
import com.mucephei.app.ui.components.GlassChoiceTile
import com.mucephei.app.ui.components.GlassDialog
import com.mucephei.app.ui.components.glassAccent
import com.mucephei.app.ui.screens.HavenRequest

/** Text shared into the "MuCephei Haven" target, waiting for the user to pick what Haven should do. */
data class HavenShare(val text: String, val nonce: Long = System.nanoTime())

/** The secondary screen shown after sharing to Haven: summarize, explain, define, or just send. */
@Composable
fun HavenShareSheet(
    share: HavenShare,
    onChoose: (HavenRequest) -> Unit,
    onDismiss: () -> Unit
) {
    val accent = glassAccent()
    val text = share.text.trim()
    fun icon(i: androidx.compose.ui.graphics.vector.ImageVector) = @Composable {
        Icon(i, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
    }
    GlassDialog(
        title = "Send to Haven",
        subtitle = "Choose what Haven should do",
        icon = AutoAwesomeIcon,
        onDismiss = onDismiss
    ) {
        Text(
            text = text,
            style = HandwritingTypography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
            maxLines = 5,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(Color.White.copy(alpha = 0.07f))
                .padding(12.dp)
        )
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassChoiceTile("Summarize", false, { onChoose(HavenRequest.Summarize(text)) }, Modifier.fillMaxWidth(),
                "A short recap", icon(Icons.Rounded.Notes))
            GlassChoiceTile("Explain", false, { onChoose(HavenRequest.Explain(text)) }, Modifier.fillMaxWidth(),
                "In simple, clear terms", icon(Icons.Rounded.Lightbulb))
            GlassChoiceTile("Define", false, { onChoose(HavenRequest.Define(text.take(200))) }, Modifier.fillMaxWidth(),
                "Meaning of the term or concept", icon(Icons.Rounded.MenuBook))
            GlassChoiceTile("Just send", false, { onChoose(HavenRequest.TextPrompt(text)) }, Modifier.fillMaxWidth(),
                "Send it as your message", icon(Icons.Rounded.Send))
        }
    }
}

private val AutoAwesomeIcon = Icons.Rounded.AutoAwesome

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun HavenShareSheetPreview() {
    HavenShareSheet(
        share = HavenShare("Some shared text to work with."),
        onChoose = {},
        onDismiss = {}
    )
}

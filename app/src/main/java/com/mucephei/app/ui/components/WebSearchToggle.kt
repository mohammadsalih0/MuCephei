package com.mucephei.app.ui.components

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.mucephei.app.ai.websearch.WebSearchSettings

/**
 * Round glass button that switches web search on or off for one place in the app ([scope], see
 * [WebSearchSettings]). The first time it is turned on, a short dialog explains what leaves the device.
 * The setting is stored by [WebSearchSettings]; whoever sends the question reads it from there.
 */
@Composable
fun WebSearchToggle(scope: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val accent = glassAccent()
    var on by remember { mutableStateOf(WebSearchSettings.isEnabled(context, scope)) }
    var askConsent by remember { mutableStateOf(false) }

    fun turn(enabled: Boolean) {
        on = enabled
        WebSearchSettings.setEnabled(context, scope, enabled)
        Toast.makeText(
            context,
            if (enabled) "Web search on: questions can use live information" else "Web search off: answers stay on your device",
            Toast.LENGTH_SHORT
        ).show()
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(44.dp)
            .background(if (on) accent.copy(alpha = 0.92f) else Color.White.copy(alpha = 0.12f), CircleShape)
            .border(1.dp, if (on) accent else Color.White.copy(alpha = 0.22f), CircleShape)
            .clip(CircleShape)
            .clickable(role = Role.Switch) {
                when {
                    on -> turn(false)
                    WebSearchSettings.hasConsent(context) -> turn(true)
                    else -> askConsent = true
                }
            }
    ) {
        Icon(
            imageVector = Icons.Rounded.Public,
            contentDescription = if (on) "Web search is on" else "Web search is off",
            tint = if (on) Color.White else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
            modifier = Modifier.size(22.dp)
        )
    }

    if (askConsent) {
        GlassConfirmDialog(
            title = "Search the web?",
            message = "With web search on, the words of your question are sent to a public search service " +
                "(Bing News, Google News, DuckDuckGo or a SearXNG server) to find current information, and the " +
                "top results may be downloaded to read them. Your notes and chat history are never sent, and " +
                "the answer is still written on your device. If you are offline, I simply answer from my " +
                "built-in knowledge.",
            confirmLabel = "Turn on",
            destructive = false,
            onConfirm = {
                askConsent = false
                WebSearchSettings.giveConsent(context)
                turn(true)
            },
            onDismiss = { askConsent = false }
        )
    }
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun WebSearchTogglePreview() {
    WebSearchToggle(
        scope = "Preview"
    )
}

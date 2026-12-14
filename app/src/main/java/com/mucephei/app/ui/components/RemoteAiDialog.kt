package com.mucephei.app.ui.components

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.mucephei.app.ai.RemoteAi
import com.mucephei.app.ai.RemoteAiConfig
import com.mucephei.app.ai.RemoteProvider
import com.mucephei.app.theme.HandwritingTypography
import kotlinx.coroutines.launch

/**
 * Connect a remote AI provider with your own API key. While it is on, Ask AI, AI Actions and Haven use
 * it instead of the on-device model. The key is stored encrypted on this device.
 */
@Composable
fun RemoteAiDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val accent = glassAccent()

    val saved = remember { RemoteAi.load(context) }
    var provider by remember { mutableStateOf(saved.provider) }
    var enabled by remember { mutableStateOf(saved.enabled) }
    var model by remember { mutableStateOf(saved.model) }
    var baseUrl by remember { mutableStateOf(saved.baseUrl) }
    var apiKey by remember { mutableStateOf(saved.apiKey) }
    var showKey by remember { mutableStateOf(false) }
    var testing by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<String?>(null) }
    var testOk by remember { mutableStateOf(false) }
    var models by remember { mutableStateOf<List<String>>(emptyList()) }
    var loadingModels by remember { mutableStateOf(false) }
    var modelsError by remember { mutableStateOf<String?>(null) }

    fun pick(p: RemoteProvider) {
        models = emptyList()
        modelsError = null
        provider = p
        val stored = RemoteAi.loadFor(context, p)
        model = stored.model
        baseUrl = stored.baseUrl
        apiKey = stored.apiKey
        testResult = null
    }

    fun current() = RemoteAiConfig(enabled, provider, model.trim(), baseUrl.trim().trimEnd('/'), apiKey.trim())

    GlassDialog(
        title = "Remote AI",
        subtitle = "Use your own API key",
        icon = Icons.Rounded.Cloud,
        onDismiss = onDismiss,
        footer = {
            GlassButton(text = "Cancel", onClick = onDismiss, modifier = Modifier.weight(1f))
            GlassButton(
                text = "Save",
                filled = true,
                onClick = {
                    RemoteAi.save(context, current())
                    Toast.makeText(
                        context,
                        if (current().ready) "Using ${provider.label}" else "Using the on-device model",
                        Toast.LENGTH_SHORT
                    ).show()
                    onDismiss()
                },
                modifier = Modifier.weight(1f)
            )
        }
    ) {
        GlassSwitchRow(
            title = "Use remote AI",
            subtitle = "Off: the on-device model is used",
            checked = enabled,
            onCheckedChange = { enabled = it },
            icon = Icons.Rounded.Cloud
        )

        Text(
            text = "Provider",
            style = HandwritingTypography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface
        )
        RemoteProvider.values().toList().chunked(2).forEach { rowItems ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                rowItems.forEach { p ->
                    GlassChoiceTile(
                        title = p.label,
                        selected = provider == p,
                        onClick = { pick(p) },
                        modifier = Modifier.weight(1f)
                    )
                }
                if (rowItems.size == 1) Spacer(modifier = Modifier.weight(1f))
            }
        }

        GlassTextField(value = model, onValueChange = { model = it }, label = "Model", modifier = Modifier.fillMaxWidth())
        val canList = baseUrl.startsWith("http") && (apiKey.isNotBlank() || !RemoteAi.listNeedsKey(provider))
        GlassButton(
            text = when {
                loadingModels -> "Loading models\u2026"
                models.isNotEmpty() -> "Reload model list"
                else -> "Show available models"
            },
            icon = Icons.Rounded.Cloud,
            enabled = canList && !loadingModels,
            onClick = {
                loadingModels = true
                modelsError = null
                scope.launch {
                    RemoteAi.listModels(current().copy(enabled = true))
                        .onSuccess { models = it }
                        .onFailure { modelsError = it.message }
                    loadingModels = false
                }
            },
            modifier = Modifier.fillMaxWidth()
        )
        if (!canList && !loadingModels) {
            Text(
                text = "Enter your API key to see which models it can use.",
                style = HandwritingTypography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
            )
        }
        modelsError?.let {
            Text(text = it, style = HandwritingTypography.labelMedium, color = Color(0xFFFF8A80))
        }
        if (models.isNotEmpty()) {
            val shown = models.filter { model.isBlank() || it.contains(model.trim(), ignoreCase = true) || it == model }
            Text(
                text = "${models.size} models \u00B7 tap one to use it" + if (shown.size < models.size) " (filtered by what you typed)" else "",
                style = HandwritingTypography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
            )
            androidx.compose.foundation.layout.Column(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 240.dp)
                    .verticalScroll(androidx.compose.foundation.rememberScrollState())
            ) {
                shown.take(80).forEach { id ->
                    GlassButton(
                        text = id,
                        filled = id == model,
                        onClick = { model = id },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
        GlassTextField(
            value = baseUrl,
            onValueChange = { baseUrl = it },
            label = if (provider == RemoteProvider.CUSTOM) "Base URL (ends before /chat/completions)" else "Base URL",
            modifier = Modifier.fillMaxWidth(),
            keyboardType = KeyboardType.Uri
        )
        GlassTextField(
            value = apiKey,
            onValueChange = { apiKey = it },
            label = "API key (${provider.keyHint})",
            modifier = Modifier.fillMaxWidth(),
            visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardType = KeyboardType.Password
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            GlassButton(
                text = if (showKey) "Hide key" else "Show key",
                icon = if (showKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                onClick = { showKey = !showKey },
                modifier = Modifier.weight(1f)
            )
            GlassButton(
                text = if (testing) "Testing\u2026" else "Test connection",
                icon = Icons.Rounded.Check,
                enabled = !testing && current().copy(enabled = true).ready,
                onClick = {
                    testing = true
                    testResult = null
                    scope.launch {
                        val problem = RemoteAi.test(current().copy(enabled = true))
                        testOk = problem == null
                        testResult = problem ?: "Connected. The key and model work."
                        testing = false
                    }
                },
                modifier = Modifier.weight(1f)
            )
        }
        if (testing) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = accent)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Contacting ${provider.label}\u2026", style = HandwritingTypography.labelMedium, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f))
            }
        }
        testResult?.let {
            Text(
                text = it,
                style = HandwritingTypography.labelMedium,
                color = if (testOk) Color(0xFF6EE7A8) else Color(0xFFFF8A80)
            )
        }
        Text(
            text = "While this is on, the text you send to AI features (selected notes, pages, your questions) goes to " +
                "${provider.label} under your account and their terms. The key is stored encrypted on this phone and is " +
                "never shown in logs or backups.",
            style = HandwritingTypography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
        )
    }
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun RemoteAiDialogPreview() {
    RemoteAiDialog(
        onDismiss = {}
    )
}

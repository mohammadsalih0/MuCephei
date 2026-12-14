package com.mucephei.app.ui.components

import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Image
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.mucephei.app.ai.ImageGen
import com.mucephei.app.ai.RemoteAi
import com.mucephei.app.theme.HandwritingTypography
import kotlinx.coroutines.launch
import java.io.File

/**
 * Draw a picture from a prompt with the configured cloud provider and add it to the note's attachments.
 * The on-device text models cannot generate images, so this needs Gemini or xAI under Remote AI.
 */
@Composable
fun GenerateImageDialog(
    onUseImage: (Uri) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val accent = glassAccent()
    val config = remember { RemoteAi.load(context) }
    val supported = ImageGen.supports(config.provider) && (config.apiKey.isNotBlank() || config.provider == com.mucephei.app.ai.RemoteProvider.CUSTOM)

    var prompt by remember { mutableStateOf("") }
    var model by remember { mutableStateOf(ImageGen.model(context, config.provider)) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<File?>(null) }
    var showRemote by remember { mutableStateOf(false) }

    if (showRemote) RemoteAiDialog(onDismiss = { showRemote = false })

    GlassDialog(
        title = "Generate image",
        subtitle = if (supported) "${config.provider.label} \u00B7 $model" else "Needs a cloud provider",
        icon = Icons.Rounded.Image,
        onDismiss = { if (!busy) onDismiss() },
        footer = {
            GlassButton(text = "Close", onClick = onDismiss, enabled = !busy, modifier = Modifier.weight(1f))
            val file = result
            if (file != null) {
                GlassButton(
                    text = "Add to note",
                    filled = true,
                    onClick = {
                        onUseImage(Uri.fromFile(file))
                        onDismiss()
                    },
                    modifier = Modifier.weight(1.4f)
                )
            }
        }
    ) {
        if (!supported) {
            Text(
                text = "Image generation uses a cloud model. Connect Google Gemini or xAI with your API key under Remote AI " +
                    "(the on-device models only write text).",
                style = HandwritingTypography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            GlassButton(text = "Open Remote AI", onClick = { showRemote = true }, modifier = Modifier.fillMaxWidth())
            return@GlassDialog
        }
        GlassTextField(
            value = prompt,
            onValueChange = { prompt = it },
            label = "Describe the image",
            modifier = Modifier.fillMaxWidth()
        )
        GlassTextField(
            value = model,
            onValueChange = {
                model = it
                ImageGen.setModel(context, config.provider, it)
            },
            label = "Image model",
            modifier = Modifier.fillMaxWidth()
        )
        GlassButton(
            text = if (busy) "Generating\u2026" else if (result == null) "Generate" else "Generate again",
            icon = Icons.Rounded.Image,
            filled = result == null,
            enabled = !busy && prompt.isNotBlank() && model.isNotBlank(),
            onClick = {
                busy = true
                error = null
                scope.launch {
                    ImageGen.generate(context, config.copy(enabled = true), model.trim(), prompt.trim())
                        .onSuccess { result = it }
                        .onFailure { error = it.message }
                    busy = false
                }
            },
            modifier = Modifier.fillMaxWidth()
        )
        if (busy) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = accent)
                Spacer(modifier = Modifier.width(10.dp))
                Text("Drawing\u2026 this can take up to a minute", style = HandwritingTypography.labelMedium, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f))
            }
        }
        error?.let { Text(it, style = HandwritingTypography.labelMedium, color = Color(0xFFFF8A80)) }
        result?.let { file ->
            Box(modifier = Modifier.fillMaxWidth().height(260.dp).clip(RoundedCornerShape(18.dp))) {
                AsyncImage(
                    model = file,
                    contentDescription = "Generated image",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxWidth().height(260.dp)
                )
            }
        }
    }
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun GenerateImageDialogPreview() {
    GenerateImageDialog(
        onUseImage = {},
        onDismiss = {}
    )
}

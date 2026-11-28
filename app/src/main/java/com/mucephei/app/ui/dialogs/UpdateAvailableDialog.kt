package com.mucephei.app.ui.dialogs

import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.ui.graphics.Color
import com.mucephei.app.ui.components.glassAccent
import com.mucephei.app.ui.components.GlassButton
import com.mucephei.app.ui.components.GlassSection
import com.mucephei.app.ui.components.GlassDialog
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mucephei.app.update.DownloadState
import com.mucephei.app.update.UpdateInfo
import com.mucephei.app.update.UpdateManager
import kotlinx.coroutines.launch

@Composable
fun UpdateAvailableDialog(
    updateInfo: UpdateInfo,
    onDismiss: () -> Unit,
    /** A required update cannot be dismissed. */
    forced: Boolean = false,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var downloadState by remember { mutableStateOf<DownloadState>(DownloadState.Idle) }

    val busy = downloadState is DownloadState.Downloading || downloadState is DownloadState.Verifying
    GlassDialog(
        title = "Update available",
        subtitle = "Version ${updateInfo.versionName}" + if (forced) " \u00B7 required" else "",
        icon = Icons.Rounded.SystemUpdate,
        onDismiss = { if (!busy && !forced) onDismiss() },
        footer = {
            if (!busy && !forced) {
                GlassButton(text = "Later", onClick = onDismiss, modifier = Modifier.weight(0.8f))
            }
            GlassButton(
                text = "Release page",
                onClick = { UpdateManager.openReleasePage(context, updateInfo.releaseUrl) },
                modifier = Modifier.weight(1f)
            )
            when (val state = downloadState) {
                is DownloadState.ReadyToInstall -> GlassButton(
                    text = "Install now",
                    filled = true,
                    onClick = { UpdateManager.installApk(context, state.file) },
                    modifier = Modifier.weight(1f)
                )
                is DownloadState.Downloading, is DownloadState.Verifying -> Unit
                else -> GlassButton(
                    text = "Update",
                    icon = Icons.Rounded.Download,
                    filled = true,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        scope.launch {
                            val file = UpdateManager.downloadAndVerifyApk(context, updateInfo) { newState ->
                                downloadState = newState
                            }
                            if (file != null) {
                                UpdateManager.installApk(context, file)
                            }
                        }
                    }
                )
            }
        }
    ) {
        GlassSection(title = "What's new", icon = Icons.Rounded.SystemUpdate) {
            com.mucephei.app.ui.components.MarkdownText(
                text = updateInfo.changelog.ifBlank { "Bug fixes and improvements." },
                style = com.mucephei.app.theme.HandwritingTypography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.9f)
            )
        }
        when (val state = downloadState) {
            is DownloadState.Downloading -> GlassSection(title = "Downloading") {
                LinearProgressIndicator(
                    progress = { state.progress },
                    color = glassAccent(),
                    trackColor = Color.White.copy(alpha = 0.18f),
                    modifier = Modifier.fillMaxWidth()
                )
                Text("${(state.progress * 100).toInt()}%", style = com.mucephei.app.theme.HandwritingTypography.labelLarge, color = glassAccent())
            }
            is DownloadState.Verifying -> GlassSection(title = "Verifying") {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = glassAccent())
                    Text("Checking the file's SHA-256 integrity\u2026", style = com.mucephei.app.theme.HandwritingTypography.bodyMedium)
                }
            }
            is DownloadState.CorruptHashMismatch -> Text(
                text = "The downloaded file failed its SHA-256 check and was removed. It may be corrupt.",
                style = com.mucephei.app.theme.HandwritingTypography.bodyMedium,
                color = MaterialTheme.colorScheme.error
            )
            is DownloadState.ReadyToInstall -> Text(
                text = "Download verified. Ready to install.",
                style = com.mucephei.app.theme.HandwritingTypography.bodyMedium,
                color = glassAccent()
            )
            is DownloadState.Error -> Text(
                text = "Error: ${state.message}",
                style = com.mucephei.app.theme.HandwritingTypography.bodyMedium,
                color = MaterialTheme.colorScheme.error
            )
            else -> Unit
        }
    }
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun UpdateAvailableDialogPreview() {
    UpdateAvailableDialog(
        updateInfo = UpdateInfo(
            versionCode = 6,
            versionName = "2.3",
            downloadUrl = "https://github.com",
            releaseUrl = "https://github.com",
            sha256 = null,
            changelog = "Bug fixes and UI improvements."
        ),
        onDismiss = {}
    )
}


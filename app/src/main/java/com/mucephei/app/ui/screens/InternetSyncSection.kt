package com.mucephei.app.ui.screens

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.QrCode
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.mucephei.app.sync.P2pConnectionStatus
import com.mucephei.app.sync.P2pSyncEngine
import com.mucephei.app.sync.internet.InternetLink
import com.mucephei.app.sync.internet.LinkPhase
import com.mucephei.app.sync.internet.QrTools
import com.mucephei.app.sync.isLinked
import com.mucephei.app.theme.HandwritingTypography
import com.mucephei.app.ui.components.GlassButton
import com.mucephei.app.ui.components.GlassChoiceTile
import com.mucephei.app.ui.components.GlassSection
import com.mucephei.app.ui.components.GlassTextField
import com.mucephei.app.ui.components.glassAccent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private const val NOTICE_TEXT =
    "Sync over the internet depends on things nobody here controls: free public STUN servers (run by Google and " +
        "Cloudflare, who can see your public IP address when you start), your internet provider, your router and the " +
        "other person's network. It is best effort. It can fail, be slow, or stop working without warning, and some " +
        "mobile and work networks block it completely."

/** The "Internet" tab of the Sync dialog: direct phone-to-phone sync with no VPN and no server to rent. */
@Composable
fun InternetSyncSection(
    p2pEngine: P2pSyncEngine,
    link: InternetLink,
    onDismiss: () -> Unit,
    onOpenLiveCanvas: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val accent = glassAccent()
    val muted = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
    val linkState by link.state.collectAsState()
    val syncState by p2pEngine.syncState.collectAsState()
    val prefs = remember { context.getSharedPreferences("internet_sync", Context.MODE_PRIVATE) }

    var joining by remember { mutableStateOf(false) }
    var joinCode by remember { mutableStateOf("") }
    var joinInvite by remember { mutableStateOf<String?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    var info by remember { mutableStateOf<String?>(null) }
    var showNotice by remember { mutableStateOf(false) }
    var afterNotice by remember { mutableStateOf<(() -> Unit)?>(null) }

    // The first time, the person has to acknowledge that nothing here is guaranteed.
    fun withNotice(action: () -> Unit) {
        if (prefs.getBoolean("notice_ack", false)) {
            action()
        } else {
            afterNotice = action
            showNotice = true
        }
    }

    // What a scanned / picked / pasted invite means depends on where we are: the host expects an answer,
    // the joiner an invitation.
    val importer = rememberInviteImporter(
        onText = { text ->
            problem = null
            info = null
            if (linkState.phase == LinkPhase.WAITING_FOR_ANSWER) {
                scope.launch { link.applyAnswer(text).onFailure { problem = it.message ?: "That answer could not be used." } }
            } else {
                joinInvite = text
                info = "Invite loaded."
            }
        },
        onProblem = { problem = it }
    )

    // Always visible: what this is and what it cannot promise.
    GlassSection(title = "Good to know", icon = Icons.Rounded.Info) {
        Text(NOTICE_TEXT, style = HandwritingTypography.labelMedium, color = muted)
        Text(
            "Your notes are end-to-end encrypted, and the invites you swap are sealed with the room code. " +
                "Swap the invites within a few minutes, and send the room code by a different route if you can.",
            style = HandwritingTypography.labelMedium,
            color = muted
        )
    }

    when {
        // Paired (by any route): same card as the other tabs.
        syncState.isLinked -> {
            GlassSection(title = "Connected", icon = Icons.Rounded.Public) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(modifier = Modifier.size(10.dp).background(Color(0xFF6EE7A8), CircleShape))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(syncState.peerName ?: "Your partner", style = HandwritingTypography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                }
                Text(
                    text = "Sent ${syncState.notesSent} \u00B7 received ${syncState.notesReceived}" +
                        (if (syncState.filesPending > 0) " \u00B7 ${syncState.filesPending} files arriving" else "") +
                        (if (syncState.status == P2pConnectionStatus.SYNCING) " \u00B7 syncing\u2026" else ""),
                    style = HandwritingTypography.labelMedium,
                    color = muted
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    GlassButton(
                        text = "Live canvas",
                        icon = Icons.Rounded.Brush,
                        filled = true,
                        modifier = Modifier.weight(1.2f),
                        onClick = {
                            onDismiss()
                            onOpenLiveCanvas()
                        }
                    )
                    GlassButton(
                        text = "Sync now",
                        icon = Icons.Rounded.Sync,
                        modifier = Modifier.weight(1f),
                        onClick = { p2pEngine.syncNow() }
                    )
                }
                GlassButton(
                    text = "Disconnect",
                    tint = Color(0xFFFF7A70),
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        link.close()
                        joining = false
                        joinInvite = null
                    }
                )
            }
        }

        linkState.phase == LinkPhase.PREPARING -> {
            GlassSection(title = "Preparing\u2026", icon = Icons.Rounded.Public) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = accent)
                    Spacer(modifier = Modifier.width(10.dp))
                    Text("Finding a way through your network\u2026", style = HandwritingTypography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                }
            }
        }

        // ── Host: show the invite, then take the answer ─────────────────────────────────────
        linkState.phase == LinkPhase.WAITING_FOR_ANSWER -> {
            GlassSection(
                title = "Step 1 \u00B7 Send the invite",
                icon = Icons.Rounded.QrCode,
                description = "Send this QR code to the other person, and tell them the room code."
            ) {
                Text(linkState.code, style = HandwritingTypography.displayLarge, color = accent)
                InviteQr(invite = linkState.invite, shareTitle = "Send invite", onInfo = { info = it })
            }
            GlassSection(
                title = "Step 2 \u00B7 Import their answer",
                icon = Icons.Rounded.FlashOn,
                description = "When they send their answer back, scan it, pick the picture, or paste the text."
            ) {
                ImportButtons(importer)
                GlassButton(text = "Cancel", modifier = Modifier.fillMaxWidth(), onClick = { link.close() })
            }
        }

        // ── Joiner: show the answer and wait ────────────────────────────────────────────────
        linkState.phase == LinkPhase.WAITING_FOR_HOST -> {
            GlassSection(
                title = "Send your answer back",
                icon = Icons.Rounded.QrCode,
                description = "The host needs this QR code to finish connecting."
            ) {
                InviteQr(invite = linkState.invite, shareTitle = "Send answer", onInfo = { info = it })
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = accent)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Waiting for the host\u2026", style = HandwritingTypography.labelMedium, color = muted)
                }
                GlassButton(text = "Cancel", modifier = Modifier.fillMaxWidth(), onClick = { link.close() })
            }
        }

        linkState.phase == LinkPhase.CONNECTING -> {
            GlassSection(title = "Connecting\u2026", icon = Icons.Rounded.Public) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = accent)
                    Spacer(modifier = Modifier.width(10.dp))
                    Text("Opening a direct connection. This can take up to 30 seconds.", style = HandwritingTypography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                }
                GlassButton(text = "Cancel", modifier = Modifier.fillMaxWidth(), onClick = { link.close() })
            }
        }

        linkState.phase == LinkPhase.FAILED -> {
            GlassSection(title = "Not connected", icon = Icons.Rounded.Public) {
                Text(linkState.message ?: "The connection failed.", style = HandwritingTypography.bodyMedium, color = Color(0xFFFF8A80))
                linkState.details?.let { details ->
                    GlassButton(
                        text = "Copy details",
                        icon = Icons.Rounded.ContentCopy,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("MuCephei error details", (linkState.message ?: "") + "\n\n" + details))
                            info = "Details copied."
                        }
                    )
                }
                GlassButton(
                    text = "Try again",
                    filled = true,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        link.reset()
                        joining = false
                        joinInvite = null
                        problem = null
                    }
                )
            }
        }

        // ── Join form ───────────────────────────────────────────────────────────────────────
        joining -> {
            GlassSection(
                title = "Join a room",
                icon = Icons.Rounded.FlashOn,
                description = "You need the 8-digit room code and the invite (QR code) the host sent you."
            ) {
                GlassTextField(
                    value = joinCode,
                    onValueChange = { joinCode = it.filter { c -> c.isDigit() }.take(InternetLink.CODE_LENGTH) },
                    label = "Room code (8 digits)",
                    keyboardType = KeyboardType.Number
                )
                ImportButtons(importer)
                Text(
                    text = if (joinInvite != null) "Invite loaded \u2713" else "No invite loaded yet",
                    style = HandwritingTypography.labelMedium,
                    color = if (joinInvite != null) accent else muted
                )
                GlassButton(
                    text = "Connect",
                    filled = true,
                    enabled = joinCode.length == InternetLink.CODE_LENGTH && joinInvite != null,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        problem = null
                        withNotice {
                            scope.launch {
                                link.joinRoom(joinCode, joinInvite.orEmpty())
                                    .onFailure { problem = it.message ?: "Could not join." }
                            }
                        }
                    }
                )
                GlassButton(text = "Back", modifier = Modifier.fillMaxWidth(), onClick = { joining = false; problem = null; info = null })
            }
        }

        // ── Choose ──────────────────────────────────────────────────────────────────────────
        else -> {
            GlassSection(
                title = "Sync over the internet",
                icon = Icons.Rounded.Public,
                description = "No VPN and no account. You swap two small QR codes, once."
            ) {
                GlassChoiceTile(
                    title = "Start a room",
                    subtitle = "Get a QR invite and a code to send to the other person",
                    selected = false,
                    onClick = {
                        problem = null
                        withNotice { scope.launch { link.startRoom().onFailure { if (it !is kotlinx.coroutines.CancellationException) problem = it.message } } }
                    },
                    leading = { Icon24(Icons.Rounded.QrCode, accent) },
                    modifier = Modifier.fillMaxWidth()
                )
                GlassChoiceTile(
                    title = "Join a room",
                    subtitle = "Use the invite and code you were sent",
                    selected = false,
                    onClick = { joining = true; problem = null; info = null },
                    leading = { Icon24(Icons.Rounded.FlashOn, accent) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }

    info?.let { Text(it, style = HandwritingTypography.labelMedium, color = accent) }
    problem?.let { Text(it, style = HandwritingTypography.labelMedium, color = Color(0xFFFF8A80)) }

    if (showNotice) {
        AlertDialog(
            onDismissRequest = { showNotice = false; afterNotice = null },
            title = { Text("Nothing is guaranteed") },
            text = {
                Text(
                    NOTICE_TEXT + "\n\nYour notes stay end-to-end encrypted, but this feature is only as reliable as " +
                        "those services and networks."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    prefs.edit().putBoolean("notice_ack", true).apply()
                    showNotice = false
                    val action = afterNotice
                    afterNotice = null
                    action?.invoke()
                }) { Text("I understand") }
            },
            dismissButton = {
                TextButton(onClick = { showNotice = false; afterNotice = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun Icon24(icon: androidx.compose.ui.graphics.vector.ImageVector, tint: Color) {
    androidx.compose.material3.Icon(icon, contentDescription = null, tint = tint)
}

/** The invite as a QR code (on white, so it scans from any screen), with share and copy. */
@Composable
private fun InviteQr(invite: String?, shareTitle: String, onInfo: (String) -> Unit) {
    val context = LocalContext.current
    val bitmap by produceState<Bitmap?>(initialValue = null, invite) {
        value = if (invite == null) null else withContext(Dispatchers.Default) { QrTools.encodeOrNull(invite) }
    }
    val shown = bitmap
    if (shown != null) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(Color.White)
                .padding(8.dp),
            contentAlignment = Alignment.Center
        ) {
            Image(bitmap = shown.asImageBitmap(), contentDescription = "Invite QR code", modifier = Modifier.fillMaxWidth())
        }
    } else if (invite != null) {
        Text(
            "This invite is too large for a QR code. Use Copy text instead.",
            style = HandwritingTypography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
        )
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        GlassButton(
            text = "Share image",
            icon = Icons.Rounded.Share,
            enabled = shown != null,
            modifier = Modifier.weight(1f),
            onClick = { shown?.let { QrTools.shareImage(context, it, shareTitle) } }
        )
        GlassButton(
            text = "Copy text",
            icon = Icons.Rounded.ContentCopy,
            enabled = invite != null,
            modifier = Modifier.weight(1f),
            onClick = {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("MuCephei invite", invite.orEmpty()))
                onInfo("Copied. Paste it into a message.")
            }
        )
    }
}

@Composable
private fun ImportButtons(importer: InviteImporter) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        GlassButton(text = "Camera", icon = Icons.Rounded.CameraAlt, modifier = Modifier.weight(1f), onClick = importer.camera)
        GlassButton(text = "Photo", icon = Icons.Rounded.Image, modifier = Modifier.weight(1f), onClick = importer.photo)
        GlassButton(text = "Paste", icon = Icons.Rounded.ContentPaste, modifier = Modifier.weight(1f), onClick = importer.paste)
    }
}

class InviteImporter(val camera: () -> Unit, val photo: () -> Unit, val paste: () -> Unit)

/**
 * Three ways to bring an invite in: take a picture of the other phone's QR code with the camera, pick a picture
 * someone sent (a screenshot or a photo from the file picker), or paste the text.
 */
@Composable
private fun rememberInviteImporter(onText: (String) -> Unit, onProblem: (String) -> Unit): InviteImporter {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val latestText by rememberUpdatedState(onText)
    val latestProblem by rememberUpdatedState(onProblem)

    fun handleImage(uri: Uri) {
        scope.launch {
            val text = withContext(Dispatchers.Default) { QrTools.decode(context, uri) }
            if (text == null) {
                latestProblem("No QR code found in that picture. Try a sharper or closer one, or use Paste.")
            } else {
                latestText(text)
            }
        }
    }

    val photoLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) handleImage(uri)
    }

    var captureUri by remember { mutableStateOf<Uri?>(null) }
    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { saved ->
        val uri = captureUri
        if (saved && uri != null) handleImage(uri)
    }

    fun openCamera() {
        try {
            val dir = File(context.cacheDir, "qr_capture").apply { mkdirs() }
            val file = File(dir, "capture.jpg")
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            captureUri = uri
            cameraLauncher.launch(uri)
        } catch (e: Exception) {
            latestProblem("The camera could not be opened.")
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) openCamera() else latestProblem("Camera access is needed to take a picture of the QR code. You can pick a photo instead.")
    }

    return remember {
        InviteImporter(
            camera = {
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                    openCamera()
                } else {
                    permissionLauncher.launch(Manifest.permission.CAMERA)
                }
            },
            photo = { photoLauncher.launch("image/*") },
            paste = {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                val text = cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()?.trim()
                if (text.isNullOrBlank()) latestProblem("The clipboard is empty.") else latestText(text)
            }
        )
    }
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun InternetSyncSectionPreview() {
    val engine = com.mucephei.app.util.PreviewFakes.p2pEngine()
    InternetSyncSection(
        p2pEngine = engine,
        link = com.mucephei.app.util.PreviewFakes.internetLink(engine),
        onDismiss = {},
        onOpenLiveCanvas = {}
    )
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun Icon24Preview() {
    Icon24(
        icon = androidx.compose.material.icons.Icons.Default.Add,
        tint = androidx.compose.ui.graphics.Color(0xFFE8A25C)
    )
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun InviteQrPreview() {
    InviteQr(
        invite = "Preview",
        shareTitle = "Preview",
        onInfo = {}
    )
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun ImportButtonsPreview() {
    ImportButtons(
        importer = InviteImporter({}, {}, {})
    )
}

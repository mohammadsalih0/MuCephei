package com.mucephei.app.ui.screens

import com.mucephei.app.ui.components.GlassChoiceTile
import com.mucephei.app.sync.isLinked
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Box
import com.mucephei.app.ui.components.GlassSegmented
import com.mucephei.app.ui.components.glassAccent2
import com.mucephei.app.ui.components.glassAccent
import com.mucephei.app.ui.components.GlassTextField
import com.mucephei.app.ui.components.GlassStatusChip
import com.mucephei.app.ui.components.GlassButton
import com.mucephei.app.ui.components.GlassSection
import com.mucephei.app.ui.components.GlassDialog
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.QrCode
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.mucephei.app.sync.OpenVpnEngine
import com.mucephei.app.sync.P2pConnectionStatus
import com.mucephei.app.sync.P2pSyncEngine
import com.mucephei.app.sync.VpnProfile
import com.mucephei.app.sync.VpnHandoff
import com.mucephei.app.theme.HandwritingTypography
import com.mucephei.app.theme.ThemePreferences
import com.mucephei.app.theme.sketchyBorder

/**
 * Re-organized, clean, and intuitive P2P & OpenVPN Sync Dialog:
 * - Section 1: Local P2P Co-Op Mesh (Host / Join with 1-tap quick connect & remembered data)
 * - Section 2: OpenVPN Tunnel & Saved Profiles (.ovpn)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun P2pSyncDialog(
    p2pEngine: P2pSyncEngine,
    onDismiss: () -> Unit,
    /** The notes on this phone, so the dialog can show and change which ones are shared. */
    notes: List<com.mucephei.app.data.model.Note> = emptyList(),
    onSetShared: (com.mucephei.app.data.model.Note, Boolean) -> Unit = { _, _ -> },
    onOpenLiveCanvas: () -> Unit = {}
) {
    val context = LocalContext.current
    val themePrefs = remember { ThemePreferences(context) }
    val openVpnEngine = remember { OpenVpnEngine(context) }
    // One link for the whole app: closing this dialog must not drop an internet room.
    val internetLink = remember { com.mucephei.app.sync.internet.InternetLinkHolder.get(context, p2pEngine) }

    val syncState by p2pEngine.syncState.collectAsState()
    val detectedLocalIp = remember { p2pEngine.getLocalIpAddress() }

    var hostIpInput by remember { mutableStateOf(themePrefs.lastHostIp.ifBlank { detectedLocalIp }) }
    var roomCodeInput by remember { mutableStateOf(themePrefs.lastRoomCode) }

    val savedProfiles = remember { openVpnEngine.getSavedProfiles() }
    var selectedVpnProfile by remember { mutableStateOf<VpnProfile?>(savedProfiles.firstOrNull()) }
    var showVpnDropdown by remember { mutableStateOf(false) }

    // Launcher for importing .ovpn files
    val ovpnPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        uri?.let {
            try {
                context.contentResolver.openInputStream(it)?.use { stream ->
                    val content = stream.bufferedReader().readText()
                    val fileName = it.lastPathSegment ?: "custom.ovpn"
                    val imported = openVpnEngine.importOvpnConfig(fileName, content)
                    selectedVpnProfile = imported
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    val primaryButtonContentColor = if (MaterialTheme.colorScheme.primary.luminance() > 0.5f) Color.Black else Color.White

    val accent = glassAccent()
    val accent2 = glassAccent2()
    val disconnected = syncState.status == P2pConnectionStatus.DISCONNECTED || syncState.status == P2pConnectionStatus.ERROR
    val connectedToRoom = !disconnected && syncState.roomCode.isNotBlank()
    var tab by remember { mutableStateOf(0) }
    // Remote (VPN) connection: the other device's tunnel address and room code, entered after choosing a profile.
    var vpnPeerInput by remember { mutableStateOf(themePrefs.lastHostIp.takeIf { it != detectedLocalIp }.orEmpty()) }
    var vpnCodeInput by remember { mutableStateOf(themePrefs.lastRoomCode) }
    // The profile was handed to the VPN app and we are waiting for the tunnel to come up.
    var vpnWaiting by remember { mutableStateOf(false) }
    var vpnNote by remember { mutableStateOf<String?>(null) }
    // Remote tab: null = choosing, "join" = entering the other phone's address. (Hosting is shown from the sync state.)
    var remoteMode by remember { mutableStateOf<String?>(null) }
    // A real VPN tunnel on this phone (any VPN app). Looked up again when the tab, the VPN or the sync state changes.
    var tunnelCheck by remember { mutableStateOf(0) }
    val detectedTunnel = remember(tunnelCheck, tab, syncState.status) { p2pEngine.getTunnelIpAddress() }
    val vpnConnected = detectedTunnel != null

    // After handing the profile to the VPN app, look for the real tunnel every couple of seconds (for up to two minutes).
    LaunchedEffect(vpnWaiting) {
        var waited = 0L
        while (vpnWaiting && waited < 120_000L) {
            kotlinx.coroutines.delay(1_500L)
            waited += 1_500L
            tunnelCheck++
        }
        vpnWaiting = false
    }
    LaunchedEffect(detectedTunnel) {
        if (detectedTunnel != null) {
            vpnWaiting = false
            vpnNote = null
        }
    }

    // null: choosing; "host" or "join": the chosen path
    var mode by remember { mutableStateOf<String?>(null) }
    var pickedHost by remember { mutableStateOf<com.mucephei.app.sync.DiscoveredHost?>(null) }
    var manualAddress by remember { mutableStateOf(false) }
    val discovered by p2pEngine.discoveredHosts.collectAsState()
    val linked = syncState.isLinked
    val pairing = syncState.status == P2pConnectionStatus.PAIRING

    val summary = buildString {
        append(
            if (disconnected) "Not connected"
            else syncState.status.name.replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() }
        )
        if (connectedToRoom) append(" \u00B7 room ").append(syncState.roomCode)
        if (vpnConnected) append(" \u00B7 VPN on")
    }

    GlassDialog(
        title = "Sync",
        subtitle = summary,
        icon = Icons.Rounded.Wifi,
        onDismiss = onDismiss,
        footer = {
            GlassButton(text = "Done", onClick = onDismiss, modifier = Modifier.weight(1f), filled = true)
        }
    ) {
        GlassSegmented(
            options = listOf("Nearby", "Remote (VPN)", "Internet"),
            selectedIndex = tab,
            onSelect = { tab = it }
        )
        if (syncState.errorMessage != null) {
            Text(
                text = syncState.errorMessage!!,
                style = HandwritingTypography.labelMedium,
                color = Color(0xFFFF7A70)
            )
        }

        if (tab == 0) {
            // Look for hosts only while the person is on the "join" screen.
            val searching = disconnected && mode == "join"
            androidx.compose.runtime.DisposableEffect(searching) {
                if (searching) p2pEngine.startDiscovery()
                onDispose { p2pEngine.stopDiscovery() }
            }

            when {
                // ── Connected ──────────────────────────────────────────────────────────────
                linked -> {
                    GlassSection(title = "Connected", icon = Icons.Rounded.Wifi) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(modifier = Modifier.size(10.dp).background(Color(0xFF6EE7A8), CircleShape))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = syncState.peerName ?: "Your partner",
                                style = HandwritingTypography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Text(
                            text = "Sent ${syncState.notesSent} \u00B7 received ${syncState.notesReceived}" +
                                (if (syncState.filesPending > 0) " \u00B7 ${syncState.filesPending} files arriving" else "") +
                                (if (syncState.status == P2pConnectionStatus.SYNCING) " \u00B7 syncing\u2026" else ""),
                            style = HandwritingTypography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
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
                                p2pEngine.disconnect()
                                mode = null
                            }
                        )
                    }
                }

                // ── Waiting for someone (host) ──────────────────────────────────────────────
                pairing && syncState.isServerHost -> {
                    GlassSection(title = "Your room is open", icon = Icons.Rounded.Wifi) {
                        Text(
                            "On the other phone: Sync \u203A Join a room \u203A tap this device, then enter",
                            style = HandwritingTypography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                        )
                        Text(syncState.roomCode, style = HandwritingTypography.displayLarge, color = accent)
                        Text(
                            "Shown as \u201C${p2pEngine.deviceName()}\u201D \u00B7 ${syncState.hostIp}:${syncState.hostPort}",
                            style = HandwritingTypography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            androidx.compose.material3.CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = accent)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Waiting for a device\u2026", style = HandwritingTypography.labelMedium, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f))
                        }
                        GlassButton(
                            text = "Close the room",
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                p2pEngine.disconnect()
                                mode = null
                            }
                        )
                    }
                }

                // ── Connecting (join) ───────────────────────────────────────────────────────
                pairing -> {
                    GlassSection(title = "Connecting\u2026", icon = Icons.Rounded.Wifi) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            androidx.compose.material3.CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = accent)
                            Spacer(modifier = Modifier.width(10.dp))
                            Text("Talking to ${syncState.hostIp}", style = HandwritingTypography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                        }
                        GlassButton(text = "Cancel", modifier = Modifier.fillMaxWidth(), onClick = { p2pEngine.disconnect() })
                    }
                }

                // ── Choose ──────────────────────────────────────────────────────────────────
                mode == null || mode == "host" -> {
                    GlassSection(
                        title = "Sync with another phone",
                        icon = Icons.Rounded.Wifi,
                        description = "Both phones on the same Wi-Fi. Only the notes you share are synced, with their reactions."
                    ) {
                        GlassChoiceTile(
                            title = "Start a room",
                            subtitle = "Get a code to give to the other phone",
                            selected = false,
                            onClick = {
                                mode = "host"
                                p2pEngine.startHostingRoom()
                            },
                            leading = { Icon(Icons.Rounded.QrCode, contentDescription = null, tint = accent) },
                            modifier = Modifier.fillMaxWidth()
                        )
                        GlassChoiceTile(
                            title = "Join a room",
                            subtitle = "Find the other phone and enter its code",
                            selected = false,
                            onClick = { mode = "join" },
                            leading = { Icon(Icons.Rounded.FlashOn, contentDescription = null, tint = accent) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                // ── Join ────────────────────────────────────────────────────────────────────
                else -> {
                    GlassSection(title = "Join a room", icon = Icons.Rounded.Wifi) {
                        if (!manualAddress) {
                            if (discovered.isEmpty()) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    androidx.compose.material3.CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = accent)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        "Looking for rooms nearby\u2026 start one on the other phone.",
                                        style = HandwritingTypography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                                    )
                                }
                            }
                            discovered.forEach { host ->
                                GlassChoiceTile(
                                    title = host.name,
                                    subtitle = "${host.host}:${host.port}",
                                    selected = pickedHost == host,
                                    onClick = {
                                        pickedHost = host
                                        hostIpInput = host.host
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        } else {
                            GlassTextField(
                                value = hostIpInput,
                                onValueChange = {
                                    hostIpInput = it
                                    themePrefs.lastHostIp = it
                                },
                                label = "Host address"
                            )
                        }
                        if (pickedHost != null || manualAddress) {
                            GlassTextField(
                                value = roomCodeInput,
                                onValueChange = { roomCodeInput = it.filter { c -> c.isDigit() }.take(8) },
                                label = "Room code"
                            )
                            GlassButton(
                                text = "Connect",
                                filled = true,
                                enabled = roomCodeInput.length >= 4 && hostIpInput.isNotBlank(),
                                modifier = Modifier.fillMaxWidth(),
                                onClick = {
                                    themePrefs.lastHostIp = hostIpInput
                                    themePrefs.lastRoomCode = roomCodeInput
                                    p2pEngine.joinRoom(
                                        hostIp = hostIpInput,
                                        port = if (manualAddress) 8888 else (pickedHost?.port ?: 8888),
                                        roomCode = roomCodeInput
                                    )
                                }
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            GlassButton(
                                text = if (manualAddress) "Find nearby" else "Enter address",
                                modifier = Modifier.weight(1f),
                                onClick = { manualAddress = !manualAddress }
                            )
                            GlassButton(
                                text = "Back",
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    mode = null
                                    pickedHost = null
                                    manualAddress = false
                                }
                            )
                        }
                    }
                }
            }

            // ── What is shared ─────────────────────────────────────────────────────────────
            val sharedCount = notes.count { !it.isPrivate }
            GlassSection(
                title = "Shared notes",
                icon = Icons.Rounded.Lock,
                description = "Only these sync, with their reactions. Private notes never leave this phone."
            ) {
                Text(
                    "$sharedCount of ${notes.size} notes shared",
                    style = HandwritingTypography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (notes.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        GlassButton(
                            text = "Share all",
                            modifier = Modifier.weight(1f),
                            onClick = { notes.filter { it.isPrivate }.forEach { onSetShared(it, true) } }
                        )
                        GlassButton(
                            text = "Make all private",
                            modifier = Modifier.weight(1f),
                            onClick = { notes.filter { !it.isPrivate }.forEach { onSetShared(it, false) } }
                        )
                    }
                    Column(
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 240.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        notes.take(150).forEach { n ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = n.title.ifBlank { n.bodyText.take(40).ifBlank { "Untitled" } },
                                    style = HandwritingTypography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                androidx.compose.material3.Switch(
                                    checked = !n.isPrivate,
                                    onCheckedChange = { onSetShared(n, it) }
                                )
                            }
                        }
                    }
                }
            }
        } else if (tab == 1) {
            GlassSection(
                title = "Remote tunnel",
                icon = Icons.Rounded.VpnKey,
                description = "Sync over the internet. Both phones must be on the same VPN."
            ) {
                if (savedProfiles.isNotEmpty()) {
                    ExposedDropdownMenuBox(
                        expanded = showVpnDropdown,
                        onExpandedChange = { showVpnDropdown = !showVpnDropdown }
                    ) {
                        OutlinedTextField(
                            value = selectedVpnProfile?.profileName ?: "Select profile",
                            onValueChange = {},
                            readOnly = true,
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = showVpnDropdown) },
                            modifier = Modifier
                                .menuAnchor()
                                .fillMaxWidth(),
                            textStyle = HandwritingTypography.bodyMedium,
                            shape = RoundedCornerShape(16.dp),
                            colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = accent,
                                unfocusedBorderColor = Color.White.copy(alpha = 0.28f)
                            )
                        )
                        ExposedDropdownMenu(
                            expanded = showVpnDropdown,
                            onDismissRequest = { showVpnDropdown = false }
                        ) {
                            savedProfiles.forEach { profile ->
                                DropdownMenuItem(
                                    text = { Text(profile.profileName, style = HandwritingTypography.bodyMedium) },
                                    onClick = {
                                        selectedVpnProfile = profile
                                        openVpnEngine.importOvpnConfig(profile.profileName, profile.configContent)
                                        showVpnDropdown = false
                                    }
                                )
                            }
                        }
                    }
                }
                GlassButton(
                    text = if (savedProfiles.isEmpty()) "Import a .ovpn profile" else "Import another profile",
                    icon = Icons.Rounded.FileOpen,
                    tint = accent2,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { ovpnPickerLauncher.launch("*/*") }
                )
                GlassButton(
                    text = when {
                        vpnConnected -> "Open VPN settings"
                        vpnWaiting -> "Waiting for the VPN\u2026"
                        else -> "Connect with your VPN app"
                    },
                    filled = !vpnConnected,
                    enabled = vpnConnected || (selectedVpnProfile != null && !vpnWaiting),
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        if (vpnConnected) {
                            // The tunnel belongs to the VPN app: it is switched off there or in the system VPN settings.
                            runCatching {
                                context.startActivity(
                                    android.content.Intent(android.provider.Settings.ACTION_VPN_SETTINGS)
                                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }
                        } else {
                            when (openVpnEngine.openInVpnClient(selectedVpnProfile)) {
                                VpnHandoff.OPENED -> {
                                    vpnWaiting = true
                                    vpnNote = "Tap connect in your VPN app, then come back here."
                                }
                                VpnHandoff.NO_CLIENT ->
                                    vpnNote = "No OpenVPN app found. Install OpenVPN for Android or OpenVPN Connect, then try again."
                                VpnHandoff.FAILED ->
                                    vpnNote = "The profile could not be opened. Import it in your VPN app by hand."
                            }
                        }
                    }
                )
                vpnNote?.takeIf { !vpnConnected }?.let { note ->
                    Text(
                        text = note,
                        style = HandwritingTypography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                    )
                }
                if (detectedTunnel != null) {
                    Text(
                        text = "VPN active on this phone \u00B7 tunnel address $detectedTunnel",
                        style = HandwritingTypography.labelMedium,
                        color = accent
                    )
                } else {
                    Text(
                        text = "No active VPN found on this phone yet. Start your VPN, then check again.",
                        style = HandwritingTypography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                    )
                    GlassButton(
                        text = "Check again",
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { tunnelCheck++ }
                    )
                }
            }

            when {
                // ── Connected ──────────────────────────────────────────────────────────────
                linked -> {
                    GlassSection(title = "Connected", icon = Icons.Rounded.VpnKey) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(modifier = Modifier.size(10.dp).background(Color(0xFF6EE7A8), CircleShape))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = syncState.peerName ?: "Your partner",
                                style = HandwritingTypography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Text(
                            text = "Sent ${syncState.notesSent} \u00B7 received ${syncState.notesReceived}" +
                                (if (syncState.filesPending > 0) " \u00B7 ${syncState.filesPending} files arriving" else "") +
                                (if (syncState.status == P2pConnectionStatus.SYNCING) " \u00B7 syncing\u2026" else ""),
                            style = HandwritingTypography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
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
                                p2pEngine.disconnect()
                                remoteMode = null
                            }
                        )
                    }
                }

                // ── Waiting for someone (host) ──────────────────────────────────────────────
                pairing && syncState.isServerHost -> {
                    GlassSection(title = "Your room is open", icon = Icons.Rounded.VpnKey) {
                        Text(
                            "On the other phone: Sync \u203A Remote (VPN) \u203A Join a room, then enter this address and code",
                            style = HandwritingTypography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                        )
                        Text(
                            "${syncState.hostIp}:${syncState.hostPort}",
                            style = HandwritingTypography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(syncState.roomCode, style = HandwritingTypography.displayLarge, color = accent)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            androidx.compose.material3.CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = accent)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Waiting for a device\u2026", style = HandwritingTypography.labelMedium, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f))
                        }
                        GlassButton(
                            text = "Close the room",
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                p2pEngine.disconnect()
                                remoteMode = null
                            }
                        )
                    }
                }

                // ── Connecting (join) ───────────────────────────────────────────────────────
                pairing -> {
                    GlassSection(title = "Connecting\u2026", icon = Icons.Rounded.VpnKey) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            androidx.compose.material3.CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = accent)
                            Spacer(modifier = Modifier.width(10.dp))
                            Text("Talking to ${syncState.hostIp}", style = HandwritingTypography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                        }
                        GlassButton(
                            text = "Cancel",
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                p2pEngine.disconnect()
                            }
                        )
                    }
                }

                // ── Choose ──────────────────────────────────────────────────────────────────
                remoteMode == null -> {
                    GlassSection(
                        title = "Sync over the tunnel",
                        icon = Icons.Rounded.VpnKey,
                        description = "Both phones on the same VPN. Only the notes you share are synced, with their reactions."
                    ) {
                        GlassChoiceTile(
                            title = "Start a room",
                            subtitle = if (detectedTunnel != null) "Get an address and a code to give to the other phone"
                            else "Needs an active VPN on this phone",
                            selected = false,
                            onClick = {
                                val tunnel = detectedTunnel
                                if (tunnel == null) {
                                    tunnelCheck++
                                } else {
                                    p2pEngine.startHostingRoom(remoteAddress = tunnel)
                                }
                            },
                            leading = { Icon(Icons.Rounded.QrCode, contentDescription = null, tint = accent) },
                            modifier = Modifier.fillMaxWidth()
                        )
                        GlassChoiceTile(
                            title = "Join a room",
                            subtitle = "Enter the other phone's address and code",
                            selected = false,
                            onClick = { remoteMode = "join" },
                            leading = { Icon(Icons.Rounded.FlashOn, contentDescription = null, tint = accent) },
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (detectedTunnel == null) {
                            Text(
                                text = "Start your VPN first, then tap Start a room again.",
                                style = HandwritingTypography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                            )
                        }
                    }
                }

                // ── Join ────────────────────────────────────────────────────────────────────
                else -> {
                    GlassSection(title = "Join a room", icon = Icons.Rounded.VpnKey) {
                        GlassTextField(
                            value = vpnPeerInput,
                            onValueChange = { vpnPeerInput = it.trim() },
                            label = "Other phone's address (ip or ip:port)"
                        )
                        GlassTextField(
                            value = vpnCodeInput,
                            onValueChange = { vpnCodeInput = it.filter { c -> c.isDigit() }.take(8) },
                            label = "Room code"
                        )
                        GlassButton(
                            text = if (detectedTunnel == null) "Connect the VPN first" else "Connect",
                            filled = true,
                            enabled = detectedTunnel != null && vpnPeerInput.isNotBlank() && vpnCodeInput.length >= 4,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                themePrefs.lastHostIp = vpnPeerInput
                                themePrefs.lastRoomCode = vpnCodeInput
                                val parts = vpnPeerInput.split(":")
                                p2pEngine.joinRoom(
                                    hostIp = parts[0],
                                    port = parts.getOrNull(1)?.toIntOrNull() ?: 8888,
                                    roomCode = vpnCodeInput
                                )
                            }
                        )
                        GlassButton(
                            text = "Back",
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { remoteMode = null }
                        )
                    }
                }
            }
        } else {
            // Direct internet sync (hole punching), no VPN or server needed.
            InternetSyncSection(
                p2pEngine = p2pEngine,
                link = internetLink,
                onDismiss = onDismiss,
                onOpenLiveCanvas = onOpenLiveCanvas
            )
        }
    }
}

private fun Color.luminance(): Float {
    val r = red
    val g = green
    val b = blue
    return 0.2126f * r + 0.7152f * g + 0.0722f * b
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun P2pSyncDialogPreview() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val db = remember {
        androidx.room.Room.inMemoryDatabaseBuilder(context, com.mucephei.app.data.db.AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }
    val p2pEngine = remember { P2pSyncEngine(db.noteDao(), context.cacheDir) }
    com.mucephei.app.theme.GlassMaterialTheme(
        colorScheme = androidx.compose.material3.darkColorScheme(),
        typography = androidx.compose.material3.Typography(),
        glassify = true
    ) {
        P2pSyncDialog(
            p2pEngine = p2pEngine,
            onDismiss = {}
        )
    }
}



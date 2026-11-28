package com.mucephei.app.sync

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

enum class VpnStatus { DISCONNECTED, CONNECTING, CONNECTED, FAILED }

/** What happened when a profile was handed to a VPN app. */
enum class VpnHandoff { OPENED, NO_CLIENT, FAILED }

private const val OVPN_MIME = "application/x-openvpn-profile"

data class VpnProfile(
    val profileName: String,
    val remoteHost: String = "10.8.0.1",
    val remotePort: Int = 1194,
    val configContent: String,
    val isDefault: Boolean = true
)

data class VpnState(
    val status: VpnStatus = VpnStatus.DISCONNECTED,
    val activeProfile: VpnProfile? = null,
    val assignedTunnelIp: String? = null,
    val bytesReceived: Long = 0L,
    val bytesSent: Long = 0L,
    val errorMessage: String? = null
)

/**
 * OpenVPN profile manager: parses and stores imported .ovpn files and hands them to an installed OpenVPN app, which
 * opens the actual tunnel used for syncing across remote networks.
 */
class OpenVpnEngine(private val context: Context) {

    private val _vpnState = MutableStateFlow(VpnState())
    val vpnState: StateFlow<VpnState> = _vpnState.asStateFlow()

    /**
     * Lists all saved .ovpn profiles copied to storage / database
     */
    fun getSavedProfiles(): List<VpnProfile> {
        val list = mutableListOf<VpnProfile>()
        try {
            val vpnDir = File(context.filesDir, "mucephi_vpn")
            if (vpnDir.exists() && vpnDir.isDirectory) {
                vpnDir.listFiles()?.forEach { file ->
                    if (file.isFile && (file.name.endsWith(".ovpn") || file.name.endsWith(".txt") || file.name.startsWith("mcb_"))) {
                        val content = file.readText()
                        val host = parseRemoteHost(content) ?: "10.8.0.1"
                        val port = parseRemotePort(content) ?: 1194
                        list.add(VpnProfile(file.name, host, port, content))
                    }
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return list
    }

    /**
     * Imports an .ovpn configuration file, saves it persistently to storage, and activates it.
     */
    fun importOvpnConfig(fileName: String, configContent: String): VpnProfile {
        val remoteHost = parseRemoteHost(configContent) ?: "10.8.0.1"
        val remotePort = parseRemotePort(configContent) ?: 1194

        val profile = VpnProfile(
            profileName = fileName,
            remoteHost = remoteHost,
            remotePort = remotePort,
            configContent = configContent
        )

        saveProfileToStorage(profile)
        _vpnState.value = _vpnState.value.copy(
            activeProfile = profile,
            errorMessage = null
        )
        return profile
    }

    /**
     * Hands a profile to an OpenVPN app installed on this phone (OpenVPN for Android, OpenVPN Connect...). That app
     * imports it and opens the real tunnel once you tap connect there. This engine does not open tunnels itself;
     * [com.mucephei.app.sync.P2pSyncEngine.getTunnelIpAddress] tells the sync screen when one is really up.
     */
    fun openInVpnClient(profile: VpnProfile? = _vpnState.value.activeProfile): VpnHandoff {
        val target = profile ?: getSavedProfiles().firstOrNull() ?: return VpnHandoff.FAILED
        return try {
            val dir = File(context.cacheDir, "vpn_share").apply { mkdirs() }
            dir.listFiles()?.forEach { it.delete() } // only ever keep the profile being opened
            val safeName = target.profileName.substringAfterLast('/').substringAfterLast(':')
                .replace(Regex("[^A-Za-z0-9._-]"), "_")
                .let { if (it.endsWith(".ovpn", ignoreCase = true)) it else "$it.ovpn" }
            val file = File(dir, safeName).apply { writeText(target.configContent) }
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val view = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, OVPN_MIME)
                clipData = ClipData.newRawUri("", uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (context.packageManager.queryIntentActivities(view, 0).isEmpty()) return VpnHandoff.NO_CLIENT
            context.startActivity(Intent.createChooser(view, "Open profile in\u2026").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            VpnHandoff.OPENED
        } catch (e: Exception) {
            e.printStackTrace()
            VpnHandoff.FAILED
        }
    }

    private fun parseRemoteHost(content: String): String? {
        val line = content.lines().firstOrNull { it.trim().startsWith("remote ") } ?: return null
        val parts = line.trim().split("\\s+".toRegex())
        return parts.getOrNull(1)
    }

    private fun parseRemotePort(content: String): Int? {
        val line = content.lines().firstOrNull { it.trim().startsWith("remote ") } ?: return null
        val parts = line.trim().split("\\s+".toRegex())
        return parts.getOrNull(2)?.toIntOrNull()
    }

    private fun saveProfileToStorage(profile: VpnProfile) {
        try {
            val vpnDir = File(context.filesDir, "mucephi_vpn").apply { mkdirs() }
            File(vpnDir, profile.profileName).writeText(profile.configContent)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
}

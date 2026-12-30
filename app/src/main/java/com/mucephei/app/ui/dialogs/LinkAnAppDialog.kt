package com.mucephei.app.ui.dialogs

import android.app.Activity
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.mucephei.app.link.CosmoscopeLinks
import com.mucephei.app.link.LinkConstants
import com.mucephei.app.link.LinkGrants
import com.mucephei.app.link.LinkSecurity
import com.mucephei.app.theme.HandwritingTypography
import com.mucephei.app.ui.components.GlassButton
import com.mucephei.app.ui.components.GlassDialog
import com.mucephei.app.ui.components.GlassSwitchRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Settings > Link an app. Today the only app that can be linked is Cosmoscope.
 *
 * Linking is one tap when both apps are signed with the same key. With different keys the person compares a 6-digit
 * code once. A link is mutual: it lets Cosmoscope save notes here and lets MuCephei look names up there.
 */
@Composable
fun LinkAnAppDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val pkg = LinkConstants.COSMOSCOPE_PKG
    var tick by remember { mutableIntStateOf(0) }
    val installed = remember(tick) { LinkSecurity.isInstalled(context, pkg) }
    val grant = remember(tick) { LinkGrants.valid(context, pkg) }
    var remoteAi by remember { mutableStateOf(LinkGrants.allowRemoteAi(context)) }
    /** Does Cosmoscope have MuCephei linked on its side? null = unknown / not reachable. */
    var theirSide by remember { mutableStateOf<Boolean?>(null) }
    val sameKey = remember(tick) { installed && LinkSecurity.sameSigner(context, context.packageName, pkg) }
    val code = remember(tick) { if (installed && !sameKey) LinkSecurity.pairingCode(context, context.packageName, pkg) else null }

    LaunchedEffect(tick, installed, grant) {
        theirSide = if (!installed) null else withContext(Dispatchers.IO) { CosmoscopeLinks.hello(context) }?.get("linked")?.asBoolean
    }

    val pairLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            // The person confirmed in Cosmoscope; record the other direction here.
            LinkGrants.link(context, pkg, LinkConstants.DEFAULT_PARTNER_SCOPES)
        }
        tick++
    }

    GlassDialog(title = "Link an app", subtitle = "Cosmoscope \u00B7 sky atlas", onDismiss = onDismiss) {
        val body = MaterialTheme.colorScheme.onSurface
        when {
            !installed -> {
                Text("Cosmoscope is not installed on this phone.", style = HandwritingTypography.bodyMedium, color = body)
                Text(
                    "With Cosmoscope you can save what you see in the sky straight into your notes, and open places from your notes on the sky.",
                    style = HandwritingTypography.labelMedium, color = body.copy(alpha = 0.75f)
                )
                if (LinkConstants.COSMOSCOPE_INSTALL_URL.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    GlassButton(text = "Get Cosmoscope", filled = true, modifier = Modifier.fillMaxWidth(), onClick = { CosmoscopeLinks.offerInstall(context) })
                }
            }
            grant == null || theirSide == false -> {
                Text(
                    if (grant == null) "Cosmoscope is installed but not linked." else "Cosmoscope does not have MuCephei linked yet. Link again to finish.",
                    style = HandwritingTypography.bodyMedium, color = body
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    if (sameKey) "Both apps are signed by the same key, so this takes one tap."
                    else "The two apps are signed by different keys, so you will compare this code once: $code",
                    style = HandwritingTypography.labelMedium, color = body.copy(alpha = 0.8f)
                )
                Spacer(Modifier.height(8.dp))
                GlassButton(text = "Link Cosmoscope", filled = true, modifier = Modifier.fillMaxWidth(), onClick = {
                    try {
                        pairLauncher.launch(Intent(LinkConstants.ACTION_PAIR).setPackage(pkg))
                    } catch (_: Exception) {
                        android.widget.Toast.makeText(context, "This version of Cosmoscope cannot link yet. Please update it.", android.widget.Toast.LENGTH_LONG).show()
                    }
                })
            }
            else -> {
                Text("Linked with Cosmoscope.", style = HandwritingTypography.bodyMedium, color = body)
                Spacer(Modifier.height(6.dp))
                Text("Cosmoscope may:", style = HandwritingTypography.labelMedium, color = body.copy(alpha = 0.85f))
                grant.scopes.sorted().forEach { s ->
                    Text("\u2022 " + (LinkConstants.SCOPE_WORDS[s] ?: s), style = HandwritingTypography.labelSmall, color = body.copy(alpha = 0.75f))
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    "It can never read your note text, change or delete notes it did not create, see your keys, or change settings.",
                    style = HandwritingTypography.labelSmall, color = body.copy(alpha = 0.65f)
                )
            }
        }

        if (installed) {
            Spacer(Modifier.height(10.dp))
            GlassSwitchRow(
                title = "Let linked apps use my online AI",
                subtitle = "On: questions from Cosmoscope go to the AI provider you set up in Haven (much faster than a model on the phone). Off: only an on-device model answers.",
                checked = remoteAi,
                onCheckedChange = { remoteAi = it; LinkGrants.setAllowRemoteAi(context, it) }
            )
        }

        // Linking with Charted is started from Charted; here it can be seen and undone.
        val charted = remember(tick) { LinkGrants.valid(context, LinkConstants.CHARTED_PKG) }
        if (charted != null) {
            Spacer(Modifier.height(10.dp))
            Text("Charted is linked. It may only add new notes.", style = HandwritingTypography.labelMedium, color = body)
            GlassButton(text = "Unlink Charted", modifier = Modifier.fillMaxWidth(), onClick = {
                LinkGrants.revoke(context, LinkConstants.CHARTED_PKG)
                tick++
            })
        }

        if (grant != null) {
            Spacer(Modifier.height(8.dp))
            GlassButton(text = "Unlink Cosmoscope", modifier = Modifier.fillMaxWidth(), onClick = {
                LinkGrants.revoke(context, pkg)
                tick++
            })
        }
    }
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun LinkAnAppDialogPreview() {
    LinkAnAppDialog(
        onDismiss = {}
    )
}

package com.mucephei.app.link

import android.app.Activity
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * The pairing screen. Another app starts it FOR A RESULT ("Link an app" in that app); Android then tells us who it is.
 *
 *  - Same signing key as MuCephei: linked at once, nothing to confirm (the person already asked for it in the other app).
 *  - A different key: show a 6-digit code that the other app shows too, and the certificate fingerprint; the person
 *    compares and confirms once.
 *
 * Only packages listed in [LinkConstants.PARTNERS] can be linked in this build.
 */
class LinkPairActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val caller = callingActivity?.packageName
        if (caller == null || caller !in LinkConstants.PARTNERS || !LinkSecurity.isInstalled(this, caller)) {
            setResult(Activity.RESULT_CANCELED)
            finish()
            return
        }
        if (LinkSecurity.certDigests(this, caller).isEmpty()) {
            Toast.makeText(this, "That app's identity could not be checked.", Toast.LENGTH_LONG).show()
            setResult(Activity.RESULT_CANCELED); finish(); return
        }
        val label = runCatching { packageManager.getApplicationLabel(packageManager.getApplicationInfo(caller, 0)).toString() }.getOrDefault(caller)

        if (LinkSecurity.sameSigner(this, packageName, caller)) {
            LinkGrants.link(this, caller, LinkConstants.scopesFor(caller))
            Toast.makeText(this, "Linked with $label", Toast.LENGTH_SHORT).show()
            setResult(Activity.RESULT_OK)
            finish()
            return
        }

        val code = LinkSecurity.pairingCode(this, packageName, caller)
        val fingerprint = LinkSecurity.shortFingerprint(this, caller)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                AlertDialog(
                    onDismissRequest = { setResult(Activity.RESULT_CANCELED); finish() },
                    title = { Text("Link $label?") },
                    text = {
                        Column {
                            Text("Check that $label shows this same code:")
                            Spacer(Modifier.height(8.dp))
                            Text(code, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(4.dp))
                            Text("App: $caller\nCertificate: $fingerprint", style = MaterialTheme.typography.bodySmall)
                            Spacer(Modifier.height(12.dp))
                            Text("$label will be allowed to:", style = MaterialTheme.typography.labelLarge)
                            LinkConstants.scopesFor(caller).forEach { s ->
                                Text("\u2022 " + LinkConstants.wordsFor(caller, s), style = MaterialTheme.typography.bodySmall)
                            }
                            if (LinkConstants.SCOPE_AI_ASK in LinkConstants.scopesFor(caller)) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                if (LinkGrants.allowRemoteAi(this@LinkPairActivity))
                                    "Questions to the AI may go to your online AI provider if you set one up. You can turn that off in Link an app."
                                else "Questions to the AI stay on this phone.",
                                style = MaterialTheme.typography.bodySmall
                            )
                            }
                            Spacer(Modifier.height(8.dp))
                            Text("It can never read your note text, change or delete your notes, or see your keys.", style = MaterialTheme.typography.bodySmall)
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = {
                            LinkGrants.link(this@LinkPairActivity, caller, LinkConstants.scopesFor(caller))
                            setResult(Activity.RESULT_OK); finish()
                        }) { Text("Codes match, link") }
                    },
                    dismissButton = { TextButton(onClick = { setResult(Activity.RESULT_CANCELED); finish() }) { Text("Cancel") } }
                )
            }
        }
    }
}

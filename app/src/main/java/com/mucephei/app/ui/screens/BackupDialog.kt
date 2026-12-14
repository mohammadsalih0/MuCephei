package com.mucephei.app.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Upload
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
import androidx.compose.ui.unit.dp
import com.mucephei.app.sync.backup.AnalyzeResult
import com.mucephei.app.sync.backup.ArchiveState
import com.mucephei.app.sync.backup.BackupEngine
import com.mucephei.app.sync.backup.BackupModule
import com.mucephei.app.sync.backup.BackupOptions
import com.mucephei.app.sync.backup.BackupReport
import com.mucephei.app.sync.backup.CrashGuard
import com.mucephei.app.sync.backup.CrashReport
import com.mucephei.app.sync.backup.LegacyBackupReader
import com.mucephei.app.sync.backup.RecoveryAction
import com.mucephei.app.sync.backup.RestoreOptions
import com.mucephei.app.sync.backup.RestoreStrategy
import com.mucephei.app.sync.backup.SecretsStatus
import com.mucephei.app.theme.HandwritingTypography
import com.mucephei.app.ui.components.GlassButton
import com.mucephei.app.ui.components.GlassChoiceTile
import com.mucephei.app.ui.components.GlassDialog
import com.mucephei.app.ui.components.GlassSection
import com.mucephei.app.ui.components.GlassSwitchRow
import com.mucephei.app.ui.components.GlassTextField
import com.mucephei.app.ui.components.glassAccent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun validVault(p: String) = p.length == 6 && p.all { it.isLetterOrDigit() && it.code < 128 }

/**
 * Backup & restore in one glass dialog.
 *  Back up: pick what to include, optionally encrypt the file, optionally lock the API keys with a six-character password.
 *  Restore: pick a file, see what is inside before anything changes, choose Merge or Replace, and get a plain report.
 */
@Composable
fun BackupDialog(engine: BackupEngine, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val accent = glassAccent()

    // ── Backup state ──
    var modules by remember { mutableStateOf(BackupModule.values().toSet()) }
    var encrypt by remember { mutableStateOf(false) }
    var archivePassword by remember { mutableStateOf("") }
    var lockKeys by remember { mutableStateOf(false) }
    var vaultPassword by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }

    // ── Restore state ──
    var incoming by remember { mutableStateOf<File?>(null) }
    var analysis by remember { mutableStateOf<AnalyzeResult?>(null) }
    var unlockPassword by remember { mutableStateOf("") }
    var restoreModules by remember { mutableStateOf(BackupModule.values().toSet()) }
    var strategy by remember { mutableStateOf(RestoreStrategy.MERGE) }
    var keysPassword by remember { mutableStateOf("") }
    var report by remember { mutableStateOf<BackupReport?>(null) }
    var snapshots by remember { mutableStateOf(engine.snapshots()) }
    // Older (V1/V2) archives: read by the legacy reader, restored by the normal engine.
    var legacyMode by remember { mutableStateOf(false) }
    var legacySummary by remember { mutableStateOf<String?>(null) }

    fun analyze(file: File, password: String?) {
        busy = "Reading the backup"
        scope.launch {
            try {
                if (legacyMode) {
                    // The legacy reader only reads. It writes a clean plain copy into the cache; the normal engine
                    // then analyses and restores that copy with its usual safety rules.
                    val clean = File(context.cacheDir, "restore_legacy_clean.mucephei")
                    val lr = withContext(Dispatchers.IO) { LegacyBackupReader.read(file, password?.toCharArray(), clean) }
                    legacySummary = null
                    when (lr.state) {
                        LegacyBackupReader.State.OK -> {
                            if (file != clean) file.delete()
                            incoming = clean
                            legacySummary = lr.summary()
                            val r = engine.analyze(clean, null)
                            analysis = r
                            r.manifest?.let { m -> restoreModules = m.modules.keys.mapNotNull { k -> runCatching { BackupModule.valueOf(k) }.getOrNull() }.toSet().ifEmpty { BackupModule.values().toSet() } }
                        }
                        LegacyBackupReader.State.NEEDS_PASSWORD -> analysis = AnalyzeResult(ArchiveState.NEEDS_PASSWORD, true)
                        LegacyBackupReader.State.WRONG_PASSWORD -> analysis = AnalyzeResult(ArchiveState.WRONG_PASSWORD, true, message = lr.message)
                        else -> analysis = AnalyzeResult(ArchiveState.CORRUPT, false, message = lr.message ?: "The file could not be read")
                    }
                    return@launch
                }
                val r = engine.analyze(file, password?.toCharArray())
                analysis = r
                r.manifest?.let { m -> restoreModules = m.modules.keys.mapNotNull { k -> runCatching { BackupModule.valueOf(k) }.getOrNull() }.toSet().ifEmpty { BackupModule.values().toSet() } }
            } catch (e: Throwable) {
                analysis = AnalyzeResult(ArchiveState.CORRUPT, false, message = e.localizedMessage ?: "The file could not be read")
            } finally {
                busy = null
            }
        }
    }

    val createLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = "Creating the backup"
        scope.launch {
          try {
            val temp = File(context.cacheDir, "backup_out.mucephei")
            val result = engine.export(
                temp,
                BackupOptions(
                    modules = modules,
                    archivePassword = if (encrypt) archivePassword.toCharArray() else null,
                    vaultPassword = if (lockKeys && validVault(vaultPassword)) vaultPassword.toCharArray() else null
                )
            ) { busy = it }
            if (result.isSuccess) {
                // Check the file that was just written before it is handed over: is it what the options asked for?
                val check = engine.analyze(temp, if (encrypt) archivePassword.toCharArray() else null)
                val m = result.getOrNull()
                if (check.state != ArchiveState.OK || check.encrypted != encrypt) {
                    temp.delete()
                    message = "The backup was not saved: the file did not come out as requested " +
                        "(${if (check.encrypted) "encrypted" else "not encrypted"}). Please try again."
                } else {
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)?.use { out -> temp.inputStream().use { it.copyTo(out) } }
                        temp.delete()
                    }
                    val keysLine = when {
                        !(lockKeys && validVault(vaultPassword)) || BackupModule.HAVEN !in modules -> "API keys not included"
                        m?.hasVault == true -> "API keys locked with your six-character password"
                        else -> "no API keys were saved, so there was nothing to lock"
                    }
                    message = "Backup saved (${BackupFormatLabel()}): " + (m?.modules?.values?.sumOf { it.notes } ?: 0) +
                        " notes, " + (if (encrypt) "file encrypted" else "file NOT encrypted") + ", " + keysLine + "."
                }
            } else {
                message = "The backup could not be created: ${result.exceptionOrNull()?.localizedMessage}"
            }
          } catch (e: Throwable) {
            message = "The backup could not be saved: ${e.localizedMessage}"
          } finally {
            busy = null
          }
        }
    }

    val openLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = "Opening the file"
        scope.launch {
            // Reading a file the user picked can fail in many ways (a cloud file that is offline, a revoked permission,
            // no space). All of them end as a message here.
            try {
                val temp = File(context.cacheDir, "restore_in.mucephei")
                val copied = withContext(Dispatchers.IO) {
                    val input = context.contentResolver.openInputStream(uri) ?: return@withContext false
                    input.use { i -> temp.outputStream().use { i.copyTo(it) } }
                    true
                }
                if (!copied || temp.length() == 0L) {
                    busy = null
                    analysis = AnalyzeResult(ArchiveState.CORRUPT, false, message = "That file could not be opened")
                    return@launch
                }
                incoming = temp
                report = null
                unlockPassword = ""
                keysPassword = ""
                analyze(temp, null)
            } catch (e: Throwable) {
                busy = null
                analysis = AnalyzeResult(ArchiveState.CORRUPT, false, message = e.localizedMessage ?: "That file could not be opened")
            }
        }
    }

    GlassDialog(
        title = "Backup & restore",
        subtitle = "Format V2.9",
        icon = Icons.Rounded.Backup,
        onDismiss = { if (busy == null) onDismiss() },
        footer = { GlassButton(text = "Close", onClick = onDismiss, enabled = busy == null, modifier = Modifier.weight(1f)) }
    ) {
        busy?.let {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = accent)
                Spacer(modifier = Modifier.width(10.dp))
                Text("$it\u2026", style = HandwritingTypography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
            }
        }
        message?.let { Text(it, style = HandwritingTypography.bodyMedium, color = accent) }

        // After a restore the app restarts by itself: screens hold old copies of settings and chats in memory, and
        // would otherwise save those back over what was just restored.
        androidx.compose.runtime.LaunchedEffect(report) {
            val r = report
            if (r != null && r.needsRestart) {
                saveRestoreReport(context, r)
                kotlinx.coroutines.delay(3500)
                CrashGuard.restartApp(context)
            }
        }

        // ── Result of a restore ──
        report?.let { r ->
            GlassSection(title = if (r.ok) "Restore finished" else "Restore finished with problems", icon = Icons.Rounded.Download) {
                if (r.snapshotMade) Text("A way back was saved: you can undo this restore below.", style = HandwritingTypography.labelMedium, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f))
                r.restored.forEach { Text("\u2713 $it", style = HandwritingTypography.labelMedium, color = Color(0xFF6EE7A8)) }
                r.repaired.forEach { Text("\u21BB $it", style = HandwritingTypography.labelMedium, color = Color(0xFFFFD66B)) }
                r.skipped.forEach { Text("\u2022 $it", style = HandwritingTypography.labelMedium, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f)) }
                r.failed.forEach { Text("\u2717 $it", style = HandwritingTypography.labelMedium, color = Color(0xFFFF8A80)) }
                when (r.secrets) {
                    SecretsStatus.WRONG_PASSWORD -> Text("API keys were not restored: wrong password.", style = HandwritingTypography.labelMedium, color = Color(0xFFFFD66B))
                    SecretsStatus.RESTORED -> Text("API keys unlocked and restored.", style = HandwritingTypography.labelMedium, color = Color(0xFF6EE7A8))
                    else -> {}
                }
                if (r.needsRestart) {
                    Text("MuCephei restarts in a moment to finish. This report is shown again after the restart.", style = HandwritingTypography.labelMedium, color = glassAccent())
                    GlassButton(text = "Restart now", filled = true, modifier = Modifier.fillMaxWidth(), onClick = {
                        saveRestoreReport(context, r)
                        CrashGuard.restartApp(context)
                    })
                }
            }
        }

        // ── Back up ──
        GlassSection(title = "Back up", icon = Icons.Rounded.Upload, description = "Choose what goes in the file.") {
            BackupModule.values().forEach { m ->
                GlassSwitchRow(
                    title = m.label,
                    subtitle = m.hint,
                    checked = m in modules,
                    onCheckedChange = { on -> modules = if (on) modules + m else modules - m }
                )
            }
            GlassSwitchRow(title = "Encrypt the file", subtitle = "Needs this password to open at all", checked = encrypt, onCheckedChange = { encrypt = it })
            if (encrypt) {
                GlassTextField(value = archivePassword, onValueChange = { archivePassword = it }, label = "Backup password", modifier = Modifier.fillMaxWidth())
            }
            if (BackupModule.HAVEN in modules) {
                GlassSwitchRow(
                    title = "Include API keys",
                    subtitle = "Locked with a six-letter or digit password. Without it the keys stay out of the file.",
                    checked = lockKeys,
                    onCheckedChange = { lockKeys = it }
                )
                if (lockKeys) {
                    GlassTextField(
                        value = vaultPassword,
                        onValueChange = { vaultPassword = it.filter { c -> c.isLetterOrDigit() && c.code < 128 }.take(6) },
                        label = "Key lock (6 letters or digits)",
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
            if (BackupModule.OASIS in modules && !encrypt) {
                Text(
                    "This backup would contain browser sessions and saved logins. Encrypting the file is strongly recommended.",
                    style = HandwritingTypography.labelMedium,
                    color = Color(0xFFFFD66B)
                )
            }
            val canCreate = busy == null && modules.isNotEmpty() && (!encrypt || archivePassword.length >= 4) && (!lockKeys || validVault(vaultPassword) || BackupModule.HAVEN !in modules)
            GlassButton(
                text = "Create backup",
                icon = Icons.Rounded.Upload,
                filled = true,
                enabled = canCreate,
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    message = null
                    createLauncher.launch("MuCephei_" + SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date()) + ".mucephei")
                }
            )
        }

        // ── Restore ──
        GlassSection(title = "Restore", icon = Icons.Rounded.Download, description = "You see what is inside before anything changes.") {
            GlassSwitchRow(
                title = "Older backup (V1 or V2)",
                subtitle = "Use the legacy reader to open it. It only reads; the current engine decides how to restore, with a safety snapshot and your choice of merge or replace.",
                checked = legacyMode,
                onCheckedChange = { on ->
                    if (busy == null) {
                        incoming?.delete()
                        incoming = null; analysis = null; unlockPassword = ""; legacySummary = null
                        legacyMode = on
                    }
                }
            )
            GlassButton(
                text = if (incoming == null) "Choose a backup file" else "Choose a different file",
                icon = Icons.Rounded.Download,
                enabled = busy == null,
                modifier = Modifier.fillMaxWidth(),
                onClick = { openLauncher.launch(arrayOf("*/*")) }
            )
            val a = analysis
            if (a != null) {
                when (a.state) {
                    ArchiveState.NEEDS_PASSWORD, ArchiveState.WRONG_PASSWORD -> {
                        Text(
                            if (a.state == ArchiveState.WRONG_PASSWORD) "That password did not open the file. Try again." else "This backup is encrypted.",
                            style = HandwritingTypography.labelMedium,
                            color = if (a.state == ArchiveState.WRONG_PASSWORD) Color(0xFFFF8A80) else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f)
                        )
                        GlassTextField(value = unlockPassword, onValueChange = { unlockPassword = it }, label = "Backup password", modifier = Modifier.fillMaxWidth())
                        GlassButton(
                            text = "Open",
                            filled = true,
                            enabled = unlockPassword.isNotEmpty() && busy == null,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { incoming?.let { analyze(it, unlockPassword) } }
                        )
                    }
                    ArchiveState.CORRUPT -> Text("This file cannot be used: ${a.message ?: "it is damaged"}", style = HandwritingTypography.labelMedium, color = Color(0xFFFF8A80))
                    ArchiveState.OK -> {
                        val m = a.manifest
                        val df = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
                        Text(
                            buildString {
                                append("Made ").append(df.format(Date(m?.createdAt ?: 0L)))
                                if (!m?.device.isNullOrBlank()) append(" on ").append(m!!.device)
                                append(" \u00B7 ").append(m?.formatVersion ?: "")
                                if (a.legacy) append(" (older format)")
                                append("\n").append(if (a.encrypted) "\uD83D\uDD12 Encrypted (unlocked)" else "Not encrypted")
                                if (m?.hasVault == true) append(" \u00B7 contains locked API keys")
                            },
                            style = HandwritingTypography.labelMedium, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f)
                        )
                        legacySummary?.let { Text(it, style = HandwritingTypography.labelMedium, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f)) }
                        val present = m?.modules?.keys?.mapNotNull { k -> runCatching { BackupModule.valueOf(k) }.getOrNull() }?.toSet() ?: BackupModule.values().toSet()
                        (if (a.legacy) BackupModule.values().toList() else BackupModule.values().filter { it in present }).forEach { mod ->
                            val info = m?.modules?.get(mod.name)
                            GlassSwitchRow(
                                title = mod.label,
                                subtitle = info?.let { i -> listOfNotNull(i.notes.takeIf { it > 0 }?.let { "$it notes" }, i.files.takeIf { it > 0 }?.let { "$it files" }).joinToString(" \u00B7 ") }?.ifBlank { null },
                                checked = mod in restoreModules,
                                onCheckedChange = { on -> restoreModules = if (on) restoreModules + mod else restoreModules - mod }
                            )
                        }
                        if (m?.hasVault == true) {
                            Text("This backup has locked API keys. Enter their six-character password, or leave it empty to skip them.", style = HandwritingTypography.labelMedium, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f))
                            GlassTextField(
                                value = keysPassword,
                                onValueChange = { keysPassword = it.filter { c -> c.isLetterOrDigit() && c.code < 128 }.take(6) },
                                label = "Key lock password",
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        GlassChoiceTile(
                            title = "Merge",
                            subtitle = "Keep what is here and add or update from the backup. Newer notes on this phone win.",
                            selected = strategy == RestoreStrategy.MERGE,
                            onClick = { strategy = RestoreStrategy.MERGE },
                            modifier = Modifier.fillMaxWidth()
                        )
                        GlassChoiceTile(
                            title = "Replace",
                            subtitle = "Make the notes match the backup exactly. A way back is saved first.",
                            selected = strategy == RestoreStrategy.REPLACE,
                            onClick = { strategy = RestoreStrategy.REPLACE },
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (m?.skippedLargeFiles?.isNotEmpty() == true) {
                            Text("${m.skippedLargeFiles.size} very large files were not included when this backup was made.", style = HandwritingTypography.labelSmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                        }
                        GlassButton(
                            text = "Restore",
                            filled = true,
                            enabled = busy == null && restoreModules.isNotEmpty(),
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                val file = incoming ?: return@GlassButton
                                message = null
                                busy = "Restoring"
                                scope.launch {
                                  try {
                                    val r = engine.restore(
                                        file,
                                        if (a.encrypted) unlockPassword.toCharArray() else null,
                                        keysPassword.takeIf { it.isNotEmpty() }?.toCharArray(),
                                        RestoreOptions(modules = restoreModules, strategy = strategy)
                                    ) { busy = it }
                                    report = r
                                    snapshots = engine.snapshots()
                                    busy = null
                                    file.delete()
                                    incoming = null
                                    analysis = null
                                  } catch (e: Throwable) {
                                    report = BackupReport().also { it.failed.add("The restore stopped: ${e.localizedMessage}") }
                                    busy = null
                                  }
                                }
                            }
                        )
                    }
                }
            }

            if (snapshots.isNotEmpty()) {
                val when_ = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(snapshots.first().lastModified()))
                GlassButton(
                    text = "Undo the last restore ($when_)",
                    tint = Color(0xFFFFB38A),
                    enabled = busy == null,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        busy = "Going back"
                        scope.launch {
                            report = engine.undoLastRestore { busy = it }
                            snapshots = engine.snapshots()
                            busy = null
                        }
                    }
                )
            }
        }
    }
}

private fun BackupFormatLabel() = com.mucephei.app.sync.backup.BackupFormat.VERSION

/**
 * Shown at launch when the last session did not end cleanly. It says what probably happened, lists what was already
 * fixed on its own, and offers the remaining fixes with the least harmful first. Nothing is applied without a tap.
 */
@Composable
fun CrashRecoveryDialog(report: CrashReport, engine: BackupEngine, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var result by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var showTechnical by remember { mutableStateOf(false) }

    GlassDialog(
        title = "MuCephei closed unexpectedly",
        subtitle = "Your notes are safe",
        icon = Icons.Rounded.Backup,
        onDismiss = {
            CrashGuard.acknowledge(context)
            onDismiss()
        },
        footer = {
            GlassButton(
                text = if (result != null) "Restart now" else "Continue",
                filled = result != null,
                modifier = Modifier.weight(1f),
                onClick = {
                    CrashGuard.acknowledge(context)
                    if (result != null) CrashGuard.restartApp(context) else onDismiss()
                }
            )
        }
    ) {
        Text(report.summary, style = HandwritingTypography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
        report.autoFixed.forEach { Text("\u2713 $it", style = HandwritingTypography.labelMedium, color = Color(0xFF6EE7A8)) }
        if (report.suggestions.isEmpty() && report.autoFixed.isEmpty()) {
            Text("Nothing looks wrong with your data, so no change was needed. If it keeps happening, restart your phone.", style = HandwritingTypography.labelMedium, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f))
        }
        result?.let { Text(it, style = HandwritingTypography.labelLarge, color = glassAccent()) }
        if (result == null && report.suggestions.isNotEmpty()) {
            Text("If it happens again, try these, gentlest first:", style = HandwritingTypography.labelMedium, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f))
            report.suggestions.forEach { action ->
                GlassChoiceTile(
                    title = action.title,
                    subtitle = action.detail + " (" + action.damage + ")",
                    selected = false,
                    onClick = {
                        if (busy) return@GlassChoiceTile
                        busy = true
                        scope.launch {
                            result = CrashGuard.apply(context, action, engine)
                            busy = false
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        GlassButton(
            text = if (showTechnical) "Hide details" else "Details",
            modifier = Modifier.fillMaxWidth(),
            onClick = { showTechnical = !showTechnical }
        )
        if (showTechnical) Text(report.technical, style = HandwritingTypography.labelSmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
    }
}


/** Keeps the report so it can be shown again after the restart. */
fun saveRestoreReport(context: android.content.Context, r: BackupReport) {
    try {
        val o = com.google.gson.JsonObject()
        fun arr(l: List<String>) = com.google.gson.JsonArray().also { a -> l.forEach { a.add(it) } }
        o.add("restored", arr(r.restored)); o.add("repaired", arr(r.repaired)); o.add("skipped", arr(r.skipped)); o.add("failed", arr(r.failed))
        o.addProperty("secrets", r.secrets.name)
        context.getSharedPreferences("backup_state", android.content.Context.MODE_PRIVATE).edit().putString("last_report", o.toString()).commit()
    } catch (_: Exception) {
    }
}

/** The report of the last restore, shown once after the restart. */
@Composable
fun RestoreReportDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val data = remember {
        try {
            val prefs = context.getSharedPreferences("backup_state", android.content.Context.MODE_PRIVATE)
            val json = prefs.getString("last_report", null)
            prefs.edit().remove("last_report").commit()
            json?.let { com.google.gson.JsonParser.parseString(it).asJsonObject }
        } catch (e: Exception) { null }
    } ?: run { onDismiss(); return }
    fun lines(k: String) = (data.get(k) as? com.google.gson.JsonArray)?.mapNotNull { runCatching { it.asString }.getOrNull() }.orEmpty()
    GlassDialog(
        title = "Restore finished",
        subtitle = "Here is what happened",
        icon = Icons.Rounded.Download,
        onDismiss = onDismiss,
        footer = { GlassButton(text = "Close", filled = true, onClick = onDismiss, modifier = Modifier.weight(1f)) }
    ) {
        lines("restored").forEach { Text("\u2713 $it", style = HandwritingTypography.labelMedium, color = Color(0xFF6EE7A8)) }
        lines("repaired").forEach { Text("\u21BB $it", style = HandwritingTypography.labelMedium, color = Color(0xFFFFD66B)) }
        lines("skipped").forEach { Text("\u2022 $it", style = HandwritingTypography.labelMedium, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f)) }
        lines("failed").forEach { Text("\u2717 $it", style = HandwritingTypography.labelMedium, color = Color(0xFFFF8A80)) }
    }
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun BackupDialogPreview() {
    BackupDialog(
        engine = com.mucephei.app.util.PreviewFakes.backupEngine(),
        onDismiss = {}
    )
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun CrashRecoveryDialogPreview() {
    CrashRecoveryDialog(
        report = com.mucephei.app.sync.backup.CrashReport(time = 0L, kind = com.mucephei.app.sync.backup.CrashKind.UNKNOWN, summary = "The app closed unexpectedly.", technical = "Preview", startupFailures = 1, recentRestore = false, autoFixed = emptyList(), suggestions = listOf(com.mucephei.app.sync.backup.RecoveryAction.RESET_SETTINGS)),
        engine = com.mucephei.app.util.PreviewFakes.backupEngine(),
        onDismiss = {}
    )
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun RestoreReportDialogPreview() {
    RestoreReportDialog(
        onDismiss = {}
    )
}

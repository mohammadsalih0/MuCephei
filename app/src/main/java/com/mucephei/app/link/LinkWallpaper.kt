package com.mucephei.app.link

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.mucephei.app.theme.HandwritingTypography
import com.mucephei.app.ui.components.GlassButton
import com.mucephei.app.ui.components.GlassDialog
import com.mucephei.app.util.MediaNames
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

/** Credit and licence that travel with a picture used as the app wallpaper. */
data class WallpaperCreditInfo(
    val title: String?,
    val credit: String?,
    val licence: String?,
    val url: String?,
    /** "stated", "missing" or "needs_review", as the sending app judged it. */
    val status: String,
    val modified: Boolean,
    val modificationNote: String?,
    val sourceApp: String?
)

/** A wallpaper offered by a linked app, waiting for the person to confirm. The copy lives in the cache until then. */
data class PendingWallpaper(val file: File, val info: WallpaperCreditInfo)

object LinkWallpaper {
    private const val PREFS = "wallpaper_credit"
    private const val MAX_BYTES = 24L * 1024 * 1024

    private val _pending = MutableStateFlow<PendingWallpaper?>(null)
    val pending: StateFlow<PendingWallpaper?> = _pending

    /**
     * Called with the incoming intent. Copies the picture into the cache (nothing is changed yet) and raises the
     * confirmation. Returns false if the intent is not a usable wallpaper offer.
     */
    suspend fun receive(context: Context, intent: Intent): Boolean = withContext(Dispatchers.IO) {
        try {
            val uri: Uri = intent.data ?: intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri ?: return@withContext false
            if (uri.scheme != "content") return@withContext false
            val dest = File(context.cacheDir, "link_wallpaper_pending.img")
            dest.delete()
            var total = 0L
            context.contentResolver.openInputStream(uri)?.use { input ->
                dest.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        total += n
                        if (total > MAX_BYTES) { dest.delete(); return@withContext false }
                        out.write(buf, 0, n)
                    }
                }
            } ?: return@withContext false
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(dest.absolutePath, bounds)
            if (bounds.outWidth < 200 || bounds.outHeight < 200) { dest.delete(); return@withContext false }

            fun s(k: String, max: Int = 300) = intent.getStringExtra(k)?.filter { it.code >= 0x20 || it == '\n' }?.trim()?.take(max)?.ifEmpty { null }
            val status = s("credit_status", 20).takeIf { it in setOf("stated", "missing", "needs_review") } ?: "missing"
            val url = s("url", 500)?.takeIf { it.startsWith("https://") || it.startsWith("http://") }
            _pending.value = PendingWallpaper(
                dest,
                WallpaperCreditInfo(
                    title = s("title", 120), credit = s("credit"), licence = s("licence", 120), url = url, status = status,
                    modified = intent.getBooleanExtra("modified", false), modificationNote = s("modification_note"),
                    sourceApp = LinkConstants.COSMOSCOPE_PKG
                )
            )
            true
        } catch (_: Exception) { false }
    }

    fun cancel() { _pending.value?.file?.delete(); _pending.value = null }

    /** Moves the confirmed picture into the app's wallpaper folder and remembers its credit. Returns the new path. */
    suspend fun apply(context: Context): String? = withContext(Dispatchers.IO) {
        val p = _pending.value ?: return@withContext null
        try {
            val dir = File(context.filesDir, "wallpapers").apply { mkdirs() }
            val target = MediaNames.uniqueTarget(dir, "sky_wallpaper.jpg")
            p.file.copyTo(target, overwrite = false)
            p.file.delete()
            saveCredit(context, target.name, p.info)
            _pending.value = null
            target.absolutePath
        } catch (_: Exception) { null }
    }

    private fun saveCredit(context: Context, fileName: String, i: WallpaperCreditInfo) {
        val j = JSONObject().apply {
            put("title", i.title ?: JSONObject.NULL); put("credit", i.credit ?: JSONObject.NULL); put("licence", i.licence ?: JSONObject.NULL)
            put("url", i.url ?: JSONObject.NULL); put("status", i.status); put("modified", i.modified)
            put("modification_note", i.modificationNote ?: JSONObject.NULL); put("source_app", i.sourceApp ?: JSONObject.NULL)
        }
        // Keyed by file name (not full path) so it still matches after a backup restore moves the folder.
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(fileName, j.toString()).apply()
    }

    /** The credit for the wallpaper at [path], if it came from a linked app. Null for any other wallpaper. */
    fun creditFor(context: Context, path: String?): WallpaperCreditInfo? {
        if (path.isNullOrBlank()) return null
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(File(path).name, null) ?: return null
        return try {
            val j = JSONObject(raw)
            fun s(k: String) = if (j.isNull(k)) null else j.optString(k).ifBlank { null }
            WallpaperCreditInfo(s("title"), s("credit"), s("licence"), s("url"), j.optString("status", "missing"), j.optBoolean("modified"), s("modification_note"), s("source_app"))
        } catch (_: Exception) { null }
    }
}

/** The confirmation the person sees before a linked app's picture becomes the wallpaper. */
@Composable
fun LinkWallpaperHost(onApply: (String) -> Unit) {
    val pending by LinkWallpaper.pending.collectAsState()
    val context = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val p = pending ?: return
    GlassDialog(
        title = "Use this as your wallpaper?",
        subtitle = "Sent by Cosmoscope",
        onDismiss = { LinkWallpaper.cancel() },
        footer = {
            GlassButton(text = "Cancel", onClick = { LinkWallpaper.cancel() }, modifier = Modifier.weight(1f))
            GlassButton(text = "Set wallpaper", filled = true, modifier = Modifier.weight(1f), onClick = {
                scope.launch { LinkWallpaper.apply(context)?.let(onApply) }
            })
        }
    ) {
        AsyncImage(
            model = p.file, contentDescription = "Preview", contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxWidth().height(170.dp).clip(RoundedCornerShape(14.dp))
        )
        Spacer(Modifier.height(10.dp))
        CreditLines(p.info)
        Spacer(Modifier.height(6.dp))
        Text(
            "It becomes the background behind your notes. Blur and dimming start at zero and can be changed in Settings. The credit stays one tap away (the small \u201Ci\u201D).",
            style = HandwritingTypography.labelSmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
        )
    }
}

@Composable
private fun CreditLines(i: WallpaperCreditInfo) {
    val c = MaterialTheme.colorScheme.onSurface
    i.title?.let { Text(it, style = HandwritingTypography.labelLarge, color = c) }
    Text(
        when {
            i.credit != null -> "Credit: ${i.credit}"
            else -> "Credit: not stated by the source"
        }, style = HandwritingTypography.labelMedium, color = c.copy(alpha = 0.9f)
    )
    Text("Licence: ${i.licence ?: "not stated"}", style = HandwritingTypography.labelMedium, color = c.copy(alpha = 0.9f))
    if (i.status == "needs_review") Text("The source marks this credit as needing review.", style = HandwritingTypography.labelSmall, color = c.copy(alpha = 0.7f))
    if (i.modified) Text("Modified: ${i.modificationNote ?: "adjusted by the sending app"}", style = HandwritingTypography.labelSmall, color = c.copy(alpha = 0.7f))
}

/**
 * A very small "i" that appears only while the wallpaper came from a linked app. It does nothing until tapped, and
 * sits in a corner with low opacity so it does not disturb the app view.
 */
@Composable
fun WallpaperCreditBadge(wallpaperPath: String?, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val info = remember(wallpaperPath) { LinkWallpaper.creditFor(context, wallpaperPath) } ?: return
    var open by remember(wallpaperPath) { mutableStateOf(false) }
    Box(modifier = modifier.navigationBarsPadding().padding(6.dp).size(40.dp).clickable { open = true }, contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier.size(18.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.28f)),
            contentAlignment = Alignment.Center
        ) {
            Text("i", color = Color.White.copy(alpha = 0.75f), fontSize = 11.sp, fontStyle = FontStyle.Italic, fontWeight = FontWeight.Bold)
        }
    }
    if (open) {
        GlassDialog(title = "Wallpaper credit", subtitle = info.sourceApp?.let { "From Cosmoscope" }, onDismiss = { open = false }) {
            CreditLines(info)
            info.url?.let { u ->
                Spacer(Modifier.height(8.dp))
                GlassButton(text = "Open source page", modifier = Modifier.fillMaxWidth(), onClick = {
                    try { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {}
                })
            }
        }
    }
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun LinkWallpaperHostPreview() {
    LinkWallpaperHost(
        onApply = {}
    )
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun CreditLinesPreview() {
    CreditLines(
        i = WallpaperCreditInfo(title = "Preview wallpaper", credit = "Someone", licence = "CC BY 4.0", url = null, status = "stated", modified = false, modificationNote = null, sourceApp = "Preview")
    )
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun WallpaperCreditBadgePreview() {
    WallpaperCreditBadge(
        wallpaperPath = "Preview"
    )
}

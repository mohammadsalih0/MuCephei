package com.mucephei.app.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import java.io.File

/**
 * Copy an image in one MuCephei screen, paste it in another (a note's attachments). The image is kept
 * inside the app, and when possible also put on the system clipboard so other apps can paste it.
 * Pasting also accepts an image copied in any other app.
 */
object ImageClipboard {
    /** A file path or content URI string of the last image copied inside MuCephei. */
    var source by mutableStateOf<String?>(null)
        private set

    private fun toUri(s: String): Uri = if (s.startsWith("/")) Uri.fromFile(File(s)) else Uri.parse(s)

    fun copy(context: Context, imageSource: String) {
        source = imageSource
        runCatching {
            if (imageSource.startsWith("/")) {
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", File(imageSource))
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newUri(context.contentResolver, "MuCephei image", uri))
            }
        }
    }

    private fun systemClipImage(context: Context): Uri? {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = cm.primaryClip ?: return null
        if (clip.itemCount == 0) return null
        val desc = cm.primaryClipDescription
        return if (desc != null && desc.hasMimeType("image/*")) clip.getItemAt(0).uri else null
    }

    /**
     * Whether the system clipboard holds an image. Only the clip's description is looked at, never its content, so
     * asking (even on every resume) does not trigger Android's "pasted from clipboard" notice.
     */
    private fun systemHasImage(context: Context): Boolean {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        return cm.primaryClipDescription?.hasMimeType("image/*") == true
    }

    /** True when there is an image to paste (from MuCephei or the system clipboard). */
    fun hasImage(context: Context): Boolean = source != null || systemHasImage(context)

    /**
     * Call when the clipboard changed. Anything that is not an image now forgets the image copied earlier inside
     * MuCephei, so "an image is on the clipboard" stops being true once you copy something else.
     */
    fun onClipChanged(context: Context) {
        if (!systemHasImage(context)) source = null
    }

    /**
     * A private, uniquely named copy of the clipboard image, ready to attach (so pasting the same image
     * twice never makes two attachments share one file). Null when there is nothing to paste.
     */
    fun stageForPaste(context: Context): Uri? {
        val from = systemClipImage(context) ?: source?.let { toUri(it) } ?: return null
        return try {
            val dir = File(context.cacheDir, "clip").apply { mkdirs() }
            val name = "pasted_${System.currentTimeMillis()}.jpg"
            val out = File(dir, name)
            context.contentResolver.openInputStream(from)?.use { input -> out.outputStream().use { input.copyTo(it) } }
            if (out.length() > 0) Uri.fromFile(out) else null
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }
}

package com.mucephei.app.util

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.core.content.FileProvider
import java.io.File

/** What a downloaded file is, judged from its name first (servers often label everything octet-stream). */
fun downloadMime(path: String, reported: String?): String {
    val ext = path.substringAfterLast('.', "").lowercase()
    val byExt = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
    return byExt ?: reported?.takeIf { it.isNotBlank() && it != "application/octet-stream" } ?: "*/*"
}

fun isWallpaperImage(path: String): Boolean = path.substringAfterLast('.', "").lowercase() in setOf("jpg", "jpeg", "png", "webp")

/** A URI other apps may read: through our FileProvider when the folder is covered, otherwise through MediaStore. */
private fun shareableUri(context: Context, file: File): Uri? {
    try {
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    } catch (_: Exception) {
    }
    return try {
        context.contentResolver.query(
            MediaStore.Files.getContentUri("external"),
            arrayOf(MediaStore.Files.FileColumns._ID),
            "${MediaStore.Files.FileColumns.DATA}=?",
            arrayOf(file.absolutePath),
            null
        )?.use { c ->
            if (c.moveToFirst()) ContentUris.withAppendedId(MediaStore.Files.getContentUri("external"), c.getLong(0)) else null
        }
    } catch (_: Exception) {
        null
    }
}

/** Opens a downloaded file with an app that can handle its type (a PDF viewer, a video player, the installer...). */
fun openDownloadedFile(context: Context, path: String, reportedMime: String?) {
    val file = File(path)
    if (!file.exists()) {
        Toast.makeText(context, "The file is no longer there", Toast.LENGTH_SHORT).show()
        return
    }
    val uri = shareableUri(context, file)
    if (uri == null) {
        Toast.makeText(context, "Saved at $path", Toast.LENGTH_LONG).show()
        return
    }
    val intent = Intent(Intent.ACTION_VIEW)
        .setDataAndType(uri, downloadMime(path, reportedMime))
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        context.startActivity(intent)
    } catch (e: Exception) {
        Toast.makeText(context, "No app can open this type of file", Toast.LENGTH_LONG).show()
    }
}

fun shareDownloadedFile(context: Context, path: String, reportedMime: String?) {
    val file = File(path)
    val uri = if (file.exists()) shareableUri(context, file) else null
    if (uri == null) {
        Toast.makeText(context, "Could not share this file", Toast.LENGTH_SHORT).show()
        return
    }
    val send = Intent(Intent.ACTION_SEND)
        .setType(downloadMime(path, reportedMime))
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    try {
        context.startActivity(Intent.createChooser(send, "Share").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: Exception) {
    }
}

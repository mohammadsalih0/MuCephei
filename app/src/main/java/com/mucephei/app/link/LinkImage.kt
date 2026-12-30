package com.mucephei.app.link

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import com.mucephei.app.data.model.MediaItem
import com.mucephei.app.data.model.MediaItemType
import com.mucephei.app.data.model.MediaMetadata
import com.mucephei.app.util.MediaNames
import java.io.File

/**
 * Takes in the one picture a linked app may send along with `notes.create` (Cosmoscope's view of the sky).
 *
 * The picture is NOT in the request: JSON through a provider call() cannot carry it. The request names a
 * `content://app.cosmoscope.linkshare/...` URI instead, and MuCephei reads it during the call. The sender revokes
 * its grant and deletes the file the moment the call returns, so everything here happens before that: the bytes
 * are copied into MuCephei's own storage and the URI is never kept.
 *
 * Checks, in order: the authority is exactly Cosmoscope's share provider; at most [MAX_BYTES] are read; it really
 * is a JPEG that decodes; its size is sane. Any failure returns a short reason and leaves nothing behind.
 */
object LinkImage {
    private const val MAX_BYTES = 5L * 1024 * 1024
    private const val MAX_EDGE = 4096   // Cosmoscope sends at most 1600; this only stops decompression bombs
    private const val MIN_EDGE = 16

    sealed interface Result {
        class Saved(val item: MediaItem) : Result
        /** [reason] is one of: bad_uri, not_jpeg, unreadable, too_large, not_an_image, bad_size, storage_failed. */
        class Failed(val reason: String) : Result
    }

    fun ingest(context: Context, mediaDir: File, uriString: String?, mime: String?, alt: String?, caller: String): Result {
        val charted = caller == LinkConstants.CHARTED_PKG
        val authority = if (charted) LinkConstants.CHARTED_SHARE_AUTHORITY else LinkConstants.COSMOSCOPE_SHARE_AUTHORITY
        if (uriString.isNullOrBlank() || uriString.length > 500) return Result.Failed("bad_uri")
        val uri = try { Uri.parse(uriString) } catch (_: Exception) { return Result.Failed("bad_uri") }
        if (uri.scheme != "content" || uri.authority != authority) return Result.Failed("bad_uri")
        if (mime != null && mime != "image/jpeg") return Result.Failed("not_jpeg")

        val tmp = File(context.cacheDir, "link_image_${System.nanoTime()}.tmp")
        try {
            // 1. Read it, with a hard cap.
            val input = try { context.contentResolver.openInputStream(uri) } catch (_: Exception) { null }
                ?: return Result.Failed("unreadable")
            try {
                input.use { ins ->
                    tmp.outputStream().use { out ->
                        val buf = ByteArray(64 * 1024)
                        var total = 0L
                        while (true) {
                            val n = ins.read(buf)
                            if (n < 0) break
                            total += n
                            if (total > MAX_BYTES) return Result.Failed("too_large")
                            out.write(buf, 0, n)
                        }
                    }
                }
            } catch (_: Exception) {
                return Result.Failed("unreadable")
            }

            // 2. It must be a JPEG that decodes, of a sensible size.
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(tmp.path, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0 || bounds.outMimeType == null) return Result.Failed("not_an_image")
            if (bounds.outMimeType != "image/jpeg") return Result.Failed("not_jpeg")
            val longEdge = maxOf(bounds.outWidth, bounds.outHeight)
            if (longEdge > MAX_EDGE || minOf(bounds.outWidth, bounds.outHeight) < MIN_EDGE) return Result.Failed("bad_size")
            val probe = BitmapFactory.Options().apply { inSampleSize = (longEdge / 256).coerceAtLeast(1) }
            val bmp = BitmapFactory.decodeFile(tmp.path, probe) ?: return Result.Failed("not_an_image")
            bmp.recycle()

            // 3. Keep it: a copy in MuCephei's own media folder.
            val target = MediaNames.uniqueTarget(mediaDir, if (charted) "charted_scan.jpg" else "cosmoscope_view.jpg")
            try {
                tmp.copyTo(target, overwrite = false)
            } catch (_: Exception) {
                target.delete()
                return Result.Failed("storage_failed")
            }
            return Result.Saved(
                MediaItem(
                    type = MediaItemType.PHOTO,
                    uri = target.absolutePath,
                    metadata = MediaMetadata(
                        title = target.name, fileName = target.name, fileSize = target.length(), mimeType = "image/jpeg",
                        aspectRatio = bounds.outWidth.toFloat() / bounds.outHeight.toFloat(),
                        description = alt
                    )
                )
            )
        } finally {
            tmp.delete()
        }
    }
}

package com.mucephei.app.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import coil.imageLoader
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.size.Precision
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

/**
 * Small JPEG thumbnails kept on disk. The first time a photo is shown it is decoded at thumbnail size
 * (never full size) and the result is saved; after that, scrolling the feed only ever decodes a tiny
 * file, even when Coil's memory cache has evicted the bitmap.
 */
object ThumbCache {
    private const val MAX_BYTES = 64L * 1024 * 1024
    private val gate = Semaphore(2)

    private fun dir(context: Context): File = File(context.cacheDir, "thumbs").apply { mkdirs() }

    private fun fileFor(context: Context, key: String, side: Int): File {
        val digest = MessageDigest.getInstance("SHA-1").digest("$key|$side".toByteArray())
        val name = digest.joinToString("") { "%02x".format(it) }
        return File(dir(context), "$name.jpg")
    }

    fun cachedFileOrNull(context: Context, key: String, side: Int): File? =
        fileFor(context, key, side).takeIf { it.exists() && it.length() > 0 }

    /** Makes the thumbnail if it is not there yet. Safe to call repeatedly and from many tiles. */
    suspend fun ensure(context: Context, key: String, side: Int, source: Any) {
        val out = fileFor(context, key, side)
        if (out.exists() && out.length() > 0) return
        gate.withPermit {
            if (out.exists() && out.length() > 0) return
            withContext(Dispatchers.IO) {
                try {
                    val request = ImageRequest.Builder(context)
                        .data(source)
                        .size(side, side)
                        .precision(Precision.INEXACT)
                        .allowHardware(false)
                        .memoryCachePolicy(CachePolicy.DISABLED)
                        .build()
                    val bitmap = (context.imageLoader.execute(request).drawable as? BitmapDrawable)?.bitmap ?: return@withContext
                    val tmp = File(out.parentFile, out.name + ".tmp")
                    FileOutputStream(tmp).use { bitmap.compress(Bitmap.CompressFormat.JPEG, 84, it) }
                    if (!tmp.renameTo(out)) tmp.delete()
                    trim(context)
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
        }
    }

    private fun trim(context: Context) {
        val files = dir(context).listFiles() ?: return
        var total = files.sumOf { it.length() }
        if (total <= MAX_BYTES) return
        for (f in files.sortedBy { it.lastModified() }) {
            total -= f.length()
            f.delete()
            if (total <= MAX_BYTES * 3 / 4) break
        }
    }
}

/**
 * The model to hand to AsyncImage for a feed thumbnail: the cached small file when there is one,
 * otherwise the original (which Coil still decodes at the requested size) while the small file is
 * made for next time.
 */
@Composable
fun rememberThumbModel(uri: Any?, side: Int): Any? {
    val context = LocalContext.current
    val key = uri?.toString()
    val model by remember(key, side) {
        mutableStateOf<Any?>(key?.let { ThumbCache.cachedFileOrNull(context, it, side) } ?: uri)
    }
    LaunchedEffect(key, side) {
        if (key != null && uri != null) ThumbCache.ensure(context, key, side, uri)
    }
    return model
}

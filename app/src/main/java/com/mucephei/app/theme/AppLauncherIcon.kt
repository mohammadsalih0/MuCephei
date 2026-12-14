package com.mucephei.app.theme

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mucephei.app.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The app's launcher icon, as the home screen shows it: the same sunset gradient and the same ringed-planet art
 * (`ic_launcher_bg` + `ic_launcher_art`), cropped to the launcher's visible area (the middle two thirds of the
 * 108dp adaptive canvas) inside a rounded square.
 *
 * Cheap on purpose: the gradient is drawn, not loaded, and the art is decoded off the main thread, already
 * scaled down to the size it is shown at, so it costs a few tens of kilobytes instead of the full-density bitmap.
 */
@Composable
fun AppLauncherIcon(modifier: Modifier = Modifier, size: Dp = 40.dp) {
    val context = LocalContext.current
    val density = LocalDensity.current
    // The adaptive foreground is 1.5x the visible icon.
    val artSize = size * 1.5f
    val targetPx = with(density) { artSize.roundToPx() }
    val art by produceState<ImageBitmap?>(initialValue = null, targetPx) {
        value = withContext(Dispatchers.IO) { decodeScaled(context, R.drawable.ic_launcher_art, targetPx) }
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.28f))
            .background(
                Brush.verticalGradient(
                    0f to Color(0xFF0E1052),
                    0.6f to Color(0xFF2A1670),
                    1f to Color(0xFF6C2A86)
                )
            )
    ) {
        art?.let { Image(bitmap = it, contentDescription = "MuCephei", modifier = Modifier.requiredSize(artSize)) }
    }
}

private fun decodeScaled(context: Context, resId: Int, targetPx: Int): ImageBitmap? = try {
    val res = context.resources
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    res.openRawResource(resId).use { BitmapFactory.decodeStream(it, null, bounds) }
    var sample = 1
    while (bounds.outWidth / (sample * 2) >= targetPx) sample *= 2
    val opts = BitmapFactory.Options().apply {
        inSampleSize = sample
        inPreferredConfig = Bitmap.Config.ARGB_8888
    }
    res.openRawResource(resId).use { BitmapFactory.decodeStream(it, null, opts) }?.asImageBitmap()
} catch (e: Throwable) {
    null
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun AppLauncherIconPreview() {
    AppLauncherIcon()
}

package com.mucephei.app.ui.components

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.drawable.ColorDrawable
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import com.mucephei.app.data.model.MediaItem
import com.mucephei.app.theme.HandwritingTypography
import com.mucephei.app.theme.LocalGlassTheme
import com.mucephei.app.theme.glassGlow
import com.mucephei.app.theme.glassRim
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Full-screen photo viewer.
 *
 * The area around the photo is the app itself, blurred (Android 12+ window blur-behind), with a
 * soft colour wash taken from the photo. Floating glass controls: close, page counter, and an
 * action bar with Share, Crop and Remove-from-note. Pinch or double-tap to zoom; tap to hide the
 * controls.
 *
 * Crop and Remove are only offered when the matching callback is supplied. Removing detaches the
 * photo from the note; it does not delete the file.
 */
@Composable
fun GlassPhotoViewer(
    images: List<MediaItem>,
    startIndex: Int,
    onDismiss: () -> Unit,
    onRemove: ((MediaItem) -> Unit)? = null,
    onReplace: ((old: MediaItem, new: MediaItem) -> Unit)? = null
) {
    LaunchedEffect(images.isEmpty()) { if (images.isEmpty()) onDismiss() }
    if (images.isEmpty()) return

    val context = LocalContext.current
    val spec = LocalGlassTheme.current
    val glow = if (spec.enabled) spec.glowColor else MaterialTheme.colorScheme.primary
    val glow2 = if (spec.enabled) spec.glowSecondaryColor else MaterialTheme.colorScheme.tertiary

    val pagerState = rememberPagerState(initialPage = startIndex.coerceIn(0, images.lastIndex)) { images.size }
    var chromeVisible by remember { mutableStateOf(true) }
    var zoomed by remember { mutableStateOf(false) }
    var cropTarget by remember { mutableStateOf<MediaItem?>(null) }
    var confirmRemove by remember { mutableStateOf<MediaItem?>(null) }
    val current = images.getOrNull(pagerState.currentPage) ?: images.last()

    Dialog(
        onDismissRequest = { if (cropTarget != null) cropTarget = null else onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        com.mucephei.app.util.HideStatusBarInDialog()
        val view = LocalView.current
        val blurSupported = remember {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                context.getSystemService(WindowManager::class.java)?.isCrossWindowBlurEnabled == true
        }
        SideEffect {
            (view.parent as? DialogWindowProvider)?.window?.let { w ->
                w.setBackgroundDrawable(ColorDrawable(android.graphics.Color.TRANSPARENT))
                w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                if (blurSupported && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    w.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                    val lp = w.attributes
                    lp.blurBehindRadius = 48
                    w.attributes = lp
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = if (blurSupported) 0.34f else 0.92f))
        ) {
            // Colour wash from the current photo, itself blurred, for ambient light around the image.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                AsyncImage(
                    model = current.uri,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .blur(72.dp, BlurredEdgeTreatment.Unbounded)
                        .alpha(if (blurSupported) 0.38f else 0.55f)
                )
            }

            if (cropTarget == null) {
                HorizontalPager(
                    state = pagerState,
                    userScrollEnabled = !zoomed,
                    modifier = Modifier.fillMaxSize(),
                    key = { images.getOrNull(it)?.id ?: it }
                ) { page ->
                    val item = images.getOrNull(page) ?: return@HorizontalPager
                    ZoomableViewerImage(
                        uri = item.uri,
                        glow = glow,
                        onZoomChanged = { zoomed = it },
                        onTap = { chromeVisible = !chromeVisible }
                    )
                }

                AnimatedVisibility(
                    visible = chromeVisible,
                    enter = fadeIn() + slideInVertically { -it / 2 },
                    exit = fadeOut() + slideOutVertically { -it / 2 },
                    modifier = Modifier.align(Alignment.TopCenter)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ViewerRoundButton(Icons.Rounded.Close, "Close", glow, glow2, onDismiss)
                        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                            if (images.size > 1) {
                                Text(
                                    text = "${pagerState.currentPage + 1} / ${images.size}",
                                    style = HandwritingTypography.labelLarge,
                                    color = Color.White,
                                    modifier = Modifier
                                        .viewerGlass(18.dp, glow, glow2)
                                        .padding(horizontal = 14.dp, vertical = 7.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.size(44.dp))
                    }
                }

                AnimatedVisibility(
                    visible = chromeVisible,
                    enter = fadeIn() + slideInVertically { it / 2 },
                    exit = fadeOut() + slideOutVertically { it / 2 },
                    modifier = Modifier.align(Alignment.BottomCenter)
                ) {
                    Row(
                        modifier = Modifier
                            .navigationBarsPadding()
                            .padding(bottom = 20.dp)
                            .viewerGlass(30.dp, glow, glow2)
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        ViewerAction(Icons.Rounded.IosShare, "Share", Color.White) { shareImage(context, current) }
                        if (onReplace != null) {
                            ViewerAction(Icons.Rounded.Crop, "Crop", Color.White) { cropTarget = current }
                        }
                        if (onRemove != null) {
                            ViewerAction(Icons.Rounded.RemoveCircleOutline, "Remove", Color(0xFFFF9C8F)) {
                                confirmRemove = current
                            }
                        }
                    }
                }
            }

            cropTarget?.let { target ->
                CropEditor(
                    media = target,
                    glow = glow,
                    glow2 = glow2,
                    onCancel = { cropTarget = null },
                    onDone = { path ->
                        onReplace?.invoke(target, target.copy(uri = path))
                        cropTarget = null
                    }
                )
            }
        }

        confirmRemove?.let { item ->
            GlassConfirmDialog(
                title = "Remove from note?",
                message = "The photo is detached from this note. The file itself is not deleted.",
                confirmLabel = "Remove",
                onConfirm = {
                    onRemove?.invoke(item)
                    confirmRemove = null
                },
                onDismiss = { confirmRemove = null }
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Pieces
// ---------------------------------------------------------------------------------------------

internal fun Modifier.viewerGlass(corner: Dp, glow: Color, glow2: Color): Modifier {
    val shape = RoundedCornerShape(corner)
    return this
        .glassGlow(cornerRadius = corner, color = glow, blur = 22.dp, dy = 6.dp, alpha = 0.34f)
        .background(Color.White.copy(alpha = 0.13f), shape)
        .background(
            Brush.verticalGradient(0f to Color.White.copy(alpha = 0.10f), 0.55f to Color.Transparent),
            shape
        )
        .glassRim(cornerRadius = corner, strokeWidth = 1.dp, tint = glow2, rimAlpha = 0.55f, intensity = 0.6f)
}

@Composable
internal fun ViewerRoundButton(
    icon: ImageVector,
    description: String,
    glow: Color,
    glow2: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(44.dp)
            .viewerGlass(22.dp, glow, glow2)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = description, tint = Color.White, modifier = Modifier.size(22.dp))
    }
}

@Composable
private fun ViewerAction(icon: ImageVector, label: String, tint: Color, onClick: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(22.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 6.dp)
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(24.dp))
        Spacer(modifier = Modifier.size(2.dp))
        Text(label, style = HandwritingTypography.labelSmall, color = tint)
    }
}

@Composable
private fun ZoomableViewerImage(
    uri: String,
    glow: Color,
    onZoomChanged: (Boolean) -> Unit,
    onTap: () -> Unit
) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var ratio by remember { mutableStateOf<Float?>(null) }
    val transformState = rememberTransformableState { zoomChange, panChange, _ ->
        val newScale = (scale * zoomChange).coerceIn(1f, 5f)
        scale = newScale
        offset = if (newScale <= 1.01f) Offset.Zero else offset + panChange
    }
    LaunchedEffect(scale > 1.01f) { onZoomChanged(scale > 1.01f) }
    DisposableEffect(Unit) { onDispose { onZoomChanged(false) } }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .transformable(transformState, canPan = { scale > 1.01f })
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { onTap() },
                    onDoubleTap = {
                        if (scale > 1.01f) {
                            scale = 1f
                            offset = Offset.Zero
                        } else {
                            scale = 2.5f
                        }
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        val shape = RoundedCornerShape(24.dp)
        val r = ratio
        AsyncImage(
            model = uri,
            contentDescription = "Photo",
            contentScale = ContentScale.Fit,
            onSuccess = { s ->
                val sz = s.painter.intrinsicSize
                if (sz.width > 0f && sz.height > 0f) ratio = sz.width / sz.height
            },
            modifier = Modifier
                .padding(horizontal = 14.dp, vertical = 100.dp)
                .then(if (r != null) Modifier.aspectRatio(r) else Modifier.fillMaxSize())
                .graphicsLayer(
                    scaleX = scale,
                    scaleY = scale,
                    translationX = offset.x,
                    translationY = offset.y
                )
                .glassGlow(cornerRadius = 24.dp, color = glow, blur = 30.dp, dy = 10.dp, alpha = 0.42f)
                .clip(shape)
                .border(1.dp, Color.White.copy(alpha = 0.22f), shape)
        )
    }
}

private fun shareImage(context: Context, media: MediaItem) {
    try {
        val file = File(media.uri)
        val uri = if (file.exists()) {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        } else {
            Uri.parse(media.uri)
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "image/*"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share photo"))
    } catch (e: Exception) {
        e.printStackTrace()
        Toast.makeText(context, "Couldn't share this photo", Toast.LENGTH_SHORT).show()
    }
}

// ---------------------------------------------------------------------------------------------
// Crop
// ---------------------------------------------------------------------------------------------

private val CROP_RATIOS: List<Pair<String, Float?>> = listOf(
    "Free" to null,
    "1:1" to 1f,
    "4:3" to 4f / 3f,
    "3:4" to 3f / 4f,
    "16:9" to 16f / 9f
)

@Composable
private fun CropEditor(
    media: MediaItem,
    glow: Color,
    glow2: Color,
    onCancel: () -> Unit,
    onDone: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val minPx = with(density) { 56.dp.toPx() }
    val handlePx = with(density) { 44.dp.toPx() }

    var bitmap by remember(media.uri) { mutableStateOf<Bitmap?>(null) }
    var failed by remember(media.uri) { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var ratio by remember { mutableStateOf<Float?>(null) }
    var rect by remember { mutableStateOf(Rect.Zero) }
    var imageBounds by remember { mutableStateOf(Rect.Zero) }
    var fitScale by remember { mutableFloatStateOf(1f) }
    var activeHandle by remember { mutableIntStateOf(-1) }

    LaunchedEffect(media.uri) {
        val decoded = withContext(Dispatchers.IO) { decodeOrientedBitmap(context, media.uri, 4096) }
        if (decoded == null) failed = true else bitmap = decoded
    }

    fun confirmCrop() {
        val src = bitmap ?: return
        if (saving || rect == Rect.Zero) return
        saving = true
        val cropRect = rect
        val bounds = imageBounds
        val scaleUsed = fitScale
        scope.launch {
            val path = withContext(Dispatchers.IO) {
                try {
                    cropAndSave(media, src, cropRect, bounds, scaleUsed, context)
                } catch (e: Exception) {
                    e.printStackTrace()
                    null
                }
            }
            saving = false
            if (path != null) onDone(path)
            else Toast.makeText(context, "Couldn't crop this photo", Toast.LENGTH_SHORT).show()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        val bmp = bitmap
        when {
            failed -> Text(
                "This photo can't be edited.",
                color = Color.White,
                style = HandwritingTypography.bodyLarge,
                modifier = Modifier.align(Alignment.Center)
            )
            bmp == null -> CircularProgressIndicator(
                color = Color.White,
                modifier = Modifier.align(Alignment.Center)
            )
            else -> BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp)
                    .padding(top = 104.dp, bottom = 176.dp)
            ) {
                val wPx = with(density) { maxWidth.toPx() }
                val hPx = with(density) { maxHeight.toPx() }
                val scale = min(wPx / bmp.width, hPx / bmp.height)
                val iw = bmp.width * scale
                val ih = bmp.height * scale
                val bounds = Rect((wPx - iw) / 2f, (hPx - ih) / 2f, (wPx + iw) / 2f, (hPx + ih) / 2f)

                LaunchedEffect(bmp, wPx, hPx) {
                    imageBounds = bounds
                    fitScale = scale
                    ratio = null
                    rect = Rect(
                        bounds.left + iw * 0.06f,
                        bounds.top + ih * 0.06f,
                        bounds.right - iw * 0.06f,
                        bounds.bottom - ih * 0.06f
                    )
                }

                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )

                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(bounds) {
                            detectDragGestures(
                                onDragStart = { p -> activeHandle = hitTestCrop(rect, p, handlePx) },
                                onDragEnd = { activeHandle = -1 },
                                onDragCancel = { activeHandle = -1 }
                            ) { change, drag ->
                                change.consume()
                                rect = applyCropDrag(rect, activeHandle, drag, bounds, ratio, minPx)
                            }
                        }
                ) {
                    if (rect == Rect.Zero) return@Canvas
                    val dim = Color.Black.copy(alpha = 0.58f)
                    drawRect(dim, Offset.Zero, Size(size.width, rect.top))
                    drawRect(dim, Offset(0f, rect.bottom), Size(size.width, size.height - rect.bottom))
                    drawRect(dim, Offset(0f, rect.top), Size(rect.left, rect.height))
                    drawRect(dim, Offset(rect.right, rect.top), Size(size.width - rect.right, rect.height))

                    drawRect(Color.White.copy(alpha = 0.9f), rect.topLeft, rect.size, style = Stroke(1.5.dp.toPx()))
                    for (i in 1..2) {
                        val gx = rect.left + rect.width * i / 3f
                        val gy = rect.top + rect.height * i / 3f
                        drawLine(Color.White.copy(alpha = 0.30f), Offset(gx, rect.top), Offset(gx, rect.bottom), 1.dp.toPx())
                        drawLine(Color.White.copy(alpha = 0.30f), Offset(rect.left, gy), Offset(rect.right, gy), 1.dp.toPx())
                    }
                    val arm = 22.dp.toPx()
                    val sw = 4.dp.toPx()
                    fun corner(cx: Float, cy: Float, dx: Float, dy: Float) {
                        drawLine(glow, Offset(cx, cy), Offset(cx + dx * arm, cy), sw)
                        drawLine(glow, Offset(cx, cy), Offset(cx, cy + dy * arm), sw)
                    }
                    corner(rect.left, rect.top, 1f, 1f)
                    corner(rect.right, rect.top, -1f, 1f)
                    corner(rect.left, rect.bottom, 1f, -1f)
                    corner(rect.right, rect.bottom, -1f, -1f)
                }
            }
        }

        // Top bar
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ViewerRoundButton(Icons.Rounded.Close, "Cancel crop", glow, glow2, onCancel)
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Text("Crop", style = HandwritingTypography.titleMedium, color = Color.White)
            }
            ViewerRoundButton(Icons.Rounded.Check, "Apply crop", glow, glow2) { confirmCrop() }
        }

        // Aspect ratio chips
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 28.dp)
                .viewerGlass(28.dp, glow, glow2)
                .padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            CROP_RATIOS.forEach { (label, r) ->
                val selected = ratio == r
                Text(
                    text = label,
                    style = HandwritingTypography.labelLarge,
                    color = if (selected) Color.White else Color.White.copy(alpha = 0.7f),
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .background(if (selected) glow.copy(alpha = 0.55f) else Color.Transparent)
                        .clickable {
                            ratio = r
                            if (r != null && imageBounds != Rect.Zero) rect = fitRatioRect(imageBounds, r)
                        }
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                )
            }
        }

        if (saving) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.4f))
                    .clickable(enabled = false) {},
                contentAlignment = Alignment.Center
            ) { CircularProgressIndicator(color = Color.White) }
        }
    }
}

/** 0..3 = corners (TL, TR, BL, BR), 4 = move, -1 = nothing. */
private fun hitTestCrop(rect: Rect, p: Offset, radius: Float): Int {
    val corners = listOf(rect.topLeft, rect.topRight, rect.bottomLeft, rect.bottomRight)
    var best = -1
    var bestDist = radius
    corners.forEachIndexed { i, c ->
        val d = (c - p).getDistance()
        if (d < bestDist) {
            bestDist = d
            best = i
        }
    }
    if (best >= 0) return best
    return if (rect.contains(p)) 4 else -1
}

private fun applyCropDrag(
    rect: Rect,
    handle: Int,
    drag: Offset,
    bounds: Rect,
    ratio: Float?,
    minPx: Float
): Rect {
    if (handle == 4) {
        val dx = drag.x.coerceIn(bounds.left - rect.left, bounds.right - rect.right)
        val dy = drag.y.coerceIn(bounds.top - rect.top, bounds.bottom - rect.bottom)
        return rect.translate(dx, dy)
    }
    if (handle !in 0..3) return rect

    val dragged = when (handle) {
        0 -> rect.topLeft
        1 -> rect.topRight
        2 -> rect.bottomLeft
        else -> rect.bottomRight
    } + drag
    val fixed = when (handle) {
        0 -> rect.bottomRight
        1 -> rect.bottomLeft
        2 -> rect.topRight
        else -> rect.topLeft
    }
    val sx = if (handle == 0 || handle == 2) -1f else 1f
    val sy = if (handle == 0 || handle == 1) -1f else 1f
    val availW = (if (sx > 0) bounds.right - fixed.x else fixed.x - bounds.left).coerceAtLeast(minPx)
    val availH = (if (sy > 0) bounds.bottom - fixed.y else fixed.y - bounds.top).coerceAtLeast(minPx)

    var w = ((dragged.x - fixed.x) * sx).coerceIn(minPx, availW)
    var h = ((dragged.y - fixed.y) * sy).coerceIn(minPx, availH)
    if (ratio != null) {
        w = max(w, h * ratio)
        w = min(w, min(availW, availH * ratio))
        w = max(w, minPx)
        h = w / ratio
    }
    val p = Offset(fixed.x + sx * w, fixed.y + sy * h)
    return Rect(min(fixed.x, p.x), min(fixed.y, p.y), max(fixed.x, p.x), max(fixed.y, p.y))
}

private fun fitRatioRect(bounds: Rect, ratio: Float): Rect {
    var w = min(bounds.width * 0.9f, bounds.height * 0.9f * ratio)
    var h = w / ratio
    if (h > bounds.height * 0.9f) {
        h = bounds.height * 0.9f
        w = h * ratio
    }
    val cx = bounds.center.x
    val cy = bounds.center.y
    return Rect(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f)
}

private fun openUriStream(context: Context, uri: String): InputStream? {
    return try {
        val file = File(uri)
        if (file.exists()) FileInputStream(file) else context.contentResolver.openInputStream(Uri.parse(uri))
    } catch (e: Exception) {
        null
    }
}

/** Decodes a photo (downsampled so the longest side is at most [maxDim]) and applies its EXIF rotation. */
private fun decodeOrientedBitmap(context: Context, uri: String, maxDim: Int): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    openUriStream(context, uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (bounds.outWidth / sample > maxDim || bounds.outHeight / sample > maxDim) sample *= 2

    val decoded = openUriStream(context, uri)?.use {
        BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
    } ?: return null

    val orientation = try {
        openUriStream(context, uri)?.use {
            ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        } ?: ExifInterface.ORIENTATION_NORMAL
    } catch (e: Exception) {
        ExifInterface.ORIENTATION_NORMAL
    }
    val m = Matrix()
    when (orientation) {
        ExifInterface.ORIENTATION_ROTATE_90 -> m.postRotate(90f)
        ExifInterface.ORIENTATION_ROTATE_180 -> m.postRotate(180f)
        ExifInterface.ORIENTATION_ROTATE_270 -> m.postRotate(270f)
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> m.postScale(-1f, 1f)
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> m.postScale(1f, -1f)
        ExifInterface.ORIENTATION_TRANSPOSE -> {
            m.postRotate(90f)
            m.postScale(-1f, 1f)
        }
        ExifInterface.ORIENTATION_TRANSVERSE -> {
            m.postRotate(270f)
            m.postScale(-1f, 1f)
        }
        else -> return decoded
    }
    return Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, m, true)
}

/** Crops [src] to the on-screen [rect] and writes a JPEG next to the original (or in app storage). */
private fun cropAndSave(
    media: MediaItem,
    src: Bitmap,
    rect: Rect,
    bounds: Rect,
    scale: Float,
    context: Context
): String {
    val x = ((rect.left - bounds.left) / scale).roundToInt().coerceIn(0, src.width - 1)
    val y = ((rect.top - bounds.top) / scale).roundToInt().coerceIn(0, src.height - 1)
    val w = (rect.width / scale).roundToInt().coerceIn(1, src.width - x)
    val h = (rect.height / scale).roundToInt().coerceIn(1, src.height - y)
    val cropped = Bitmap.createBitmap(src, x, y, w, h)

    val originalDir = File(media.uri).parentFile?.takeIf { it.exists() && it.canWrite() }
    val dir = originalDir ?: File(context.filesDir, "cropped").apply { mkdirs() }
    val file = File(dir, "crop_${System.currentTimeMillis()}.jpg")
    FileOutputStream(file).use { cropped.compress(Bitmap.CompressFormat.JPEG, 92, it) }
    return file.absolutePath
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun GlassPhotoViewerPreview() {
    GlassPhotoViewer(
        images = listOf(MediaItem(type = com.mucephei.app.data.model.MediaItemType.PHOTO, uri = "")),
        startIndex = 0,
        onDismiss = {}
    )
}


@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun ViewerRoundButtonPreview() {
    ViewerRoundButton(
        icon = androidx.compose.material.icons.Icons.Default.Add,
        description = "Preview",
        glow = androidx.compose.ui.graphics.Color(0xFFE8A25C),
        glow2 = androidx.compose.ui.graphics.Color(0xFFE8A25C),
        onClick = {}
    )
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun ViewerActionPreview() {
    ViewerAction(
        icon = androidx.compose.material.icons.Icons.Default.Add,
        label = "Preview",
        tint = androidx.compose.ui.graphics.Color(0xFFE8A25C),
        onClick = {}
    )
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun ZoomableViewerImagePreview() {
    ZoomableViewerImage(
        uri = "https://example.com",
        glow = androidx.compose.ui.graphics.Color(0xFFE8A25C),
        onZoomChanged = {},
        onTap = {}
    )
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun CropEditorPreview() {
    CropEditor(
        media = com.mucephei.app.data.model.MediaItem(type = com.mucephei.app.data.model.MediaItemType.PHOTO, uri = ""),
        glow = androidx.compose.ui.graphics.Color(0xFFE8A25C),
        glow2 = androidx.compose.ui.graphics.Color(0xFFE8A25C),
        onCancel = {},
        onDone = {}
    )
}

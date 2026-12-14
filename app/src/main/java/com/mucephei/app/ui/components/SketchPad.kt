package com.mucephei.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.CropSquare
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FormatColorFill
import androidx.compose.material.icons.rounded.Highlight
import androidx.compose.material.icons.rounded.NorthEast
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.mucephei.app.theme.HandwritingTypography
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

enum class SketchTool(val label: String, val icon: ImageVector) {
    PEN("Pen", Icons.Rounded.Edit),
    HIGHLIGHTER("Highlighter", Icons.Rounded.Highlight),
    ERASER("Eraser", Icons.Rounded.CleaningServices),
    LINE("Line", Icons.Rounded.Remove),
    ARROW("Arrow", Icons.Rounded.NorthEast),
    RECT("Rectangle", Icons.Rounded.CropSquare),
    OVAL("Oval", Icons.Rounded.RadioButtonUnchecked)
}

enum class SketchPaper(val label: String, val color: Color?) {
    CLEAR("Clear", null),
    CREAM("Paper", Color(0xFFFFF7E6)),
    DARK("Night", Color(0xFF16161F))
}

/** One finished mark. Freehand tools keep every point; shapes keep their start and end. */
class SketchStroke(
    val tool: SketchTool,
    val color: Color,
    val widthPx: Float,
    val points: List<Offset>,
    /** Drawn by the other person in a live session. */
    val byPeer: Boolean = false
)

class SketchState {
    val strokes = mutableStateListOf<SketchStroke>()
    val redoStack = mutableStateListOf<SketchStroke>()
    var tool by mutableStateOf(SketchTool.PEN)
    var color by mutableStateOf(Color.White)
    var widthDp by mutableFloatStateOf(4f)
    var paper by mutableStateOf(SketchPaper.CLEAR)
    var size by mutableStateOf(IntSize.Zero)
    /** The other person's stroke while they are still drawing it (live sessions). */
    var peerLive by mutableStateOf<SketchStroke?>(null)
    val isEmpty: Boolean get() = strokes.isEmpty()
    /** Undo only reaches your own strokes; the other person undoes theirs. */
    val canUndo: Boolean get() = strokes.any { !it.byPeer }

    fun add(s: SketchStroke) {
        strokes.add(s)
        if (!s.byPeer) redoStack.clear()
    }
    fun undo(): Boolean {
        val i = strokes.indexOfLast { !it.byPeer }
        if (i < 0) return false
        redoStack.add(strokes.removeAt(i))
        return true
    }
    fun undoPeer() {
        val i = strokes.indexOfLast { it.byPeer }
        if (i >= 0) strokes.removeAt(i)
    }
    fun redo(): SketchStroke? {
        if (redoStack.isEmpty()) return null
        val s = redoStack.removeAt(redoStack.lastIndex)
        strokes.add(s)
        return s
    }
    fun clear() { strokes.clear(); redoStack.clear(); peerLive = null }
}

private val PALETTE = listOf(
    Color(0xFFFFFFFF), Color(0xFF111111), Color(0xFFE53935), Color(0xFFFB8C00), Color(0xFFFDD835), Color(0xFF43A047),
    Color(0xFF00ACC1), Color(0xFF1E88E5), Color(0xFF5E35B1), Color(0xFFAB47BC), Color(0xFFEC407A), Color(0xFF8D6E63)
)

private fun arrowHead(from: Offset, to: Offset, size: Float): Pair<Offset, Offset> {
    val angle = atan2(to.y - from.y, to.x - from.x)
    val spread = 0.5f
    val a = Offset(to.x - size * cos(angle - spread), to.y - size * sin(angle - spread))
    val b = Offset(to.x - size * cos(angle + spread), to.y - size * sin(angle + spread))
    return a to b
}

private fun strokeAlpha(s: SketchStroke) = if (s.tool == SketchTool.HIGHLIGHTER) 0.35f else 1f
private fun strokeWidth(s: SketchStroke) = if (s.tool == SketchTool.HIGHLIGHTER) s.widthPx * 3.2f else s.widthPx

private fun DrawScope.drawSketchStroke(s: SketchStroke) {
    val w = strokeWidth(s)
    val style = Stroke(width = w, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val color = s.color.copy(alpha = strokeAlpha(s))
    val blend = if (s.tool == SketchTool.ERASER) BlendMode.Clear else BlendMode.SrcOver
    val p0 = s.points.first()
    val p1 = s.points.last()
    when (s.tool) {
        SketchTool.PEN, SketchTool.HIGHLIGHTER, SketchTool.ERASER -> {
            if (s.points.size == 1) {
                drawCircle(color, w / 2f, p0, blendMode = blend)
            } else {
                val path = Path().apply {
                    moveTo(p0.x, p0.y)
                    for (i in 1 until s.points.size) {
                        val a = s.points[i - 1]
                        val b = s.points[i]
                        quadraticBezierTo(a.x, a.y, (a.x + b.x) / 2f, (a.y + b.y) / 2f)
                    }
                    lineTo(p1.x, p1.y)
                }
                drawPath(path, color, style = style, blendMode = blend)
            }
        }
        SketchTool.LINE -> drawLine(color, p0, p1, w, StrokeCap.Round)
        SketchTool.ARROW -> {
            drawLine(color, p0, p1, w, StrokeCap.Round)
            val (a, b) = arrowHead(p0, p1, max(18f, w * 4f))
            drawLine(color, p1, a, w, StrokeCap.Round)
            drawLine(color, p1, b, w, StrokeCap.Round)
        }
        SketchTool.RECT -> drawRect(
            color, Offset(min(p0.x, p1.x), min(p0.y, p1.y)),
            Size(kotlin.math.abs(p1.x - p0.x), kotlin.math.abs(p1.y - p0.y)), style = style
        )
        SketchTool.OVAL -> drawOval(
            color, Offset(min(p0.x, p1.x), min(p0.y, p1.y)),
            Size(kotlin.math.abs(p1.x - p0.x), kotlin.math.abs(p1.y - p0.y)), style = style
        )
    }
}

/** Renders the sketch to a PNG-ready bitmap at exactly the pad's pixel size, so nothing is ever cut off. */
fun renderSketchBitmap(state: SketchState): android.graphics.Bitmap? {
    val w = state.size.width
    val h = state.size.height
    if (w <= 0 || h <= 0 || state.isEmpty) return null
    val bitmap = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(bitmap)
    state.paper.color?.let { canvas.drawColor(it.toArgbInt()) }
    // Strokes go on their own layer so the eraser only removes ink, not the paper.
    val layer = canvas.saveLayer(0f, 0f, w.toFloat(), h.toFloat(), null)
    for (s in state.strokes) {
        val width = strokeWidth(s)
        val paint = android.graphics.Paint().apply {
            isAntiAlias = true
            style = android.graphics.Paint.Style.STROKE
            strokeWidth = width
            strokeCap = android.graphics.Paint.Cap.ROUND
            strokeJoin = android.graphics.Paint.Join.ROUND
            color = s.color.copy(alpha = strokeAlpha(s)).toArgbInt()
            if (s.tool == SketchTool.ERASER) xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.CLEAR)
        }
        val p0 = s.points.first()
        val p1 = s.points.last()
        when (s.tool) {
            SketchTool.PEN, SketchTool.HIGHLIGHTER, SketchTool.ERASER -> {
                if (s.points.size == 1) {
                    paint.style = android.graphics.Paint.Style.FILL
                    canvas.drawCircle(p0.x, p0.y, width / 2f, paint)
                } else {
                    val path = android.graphics.Path()
                    path.moveTo(p0.x, p0.y)
                    for (i in 1 until s.points.size) {
                        val a = s.points[i - 1]
                        val b = s.points[i]
                        path.quadTo(a.x, a.y, (a.x + b.x) / 2f, (a.y + b.y) / 2f)
                    }
                    path.lineTo(p1.x, p1.y)
                    canvas.drawPath(path, paint)
                }
            }
            SketchTool.LINE -> canvas.drawLine(p0.x, p0.y, p1.x, p1.y, paint)
            SketchTool.ARROW -> {
                canvas.drawLine(p0.x, p0.y, p1.x, p1.y, paint)
                val (a, b) = arrowHead(p0, p1, max(18f, width * 4f))
                canvas.drawLine(p1.x, p1.y, a.x, a.y, paint)
                canvas.drawLine(p1.x, p1.y, b.x, b.y, paint)
            }
            SketchTool.RECT -> canvas.drawRect(min(p0.x, p1.x), min(p0.y, p1.y), max(p0.x, p1.x), max(p0.y, p1.y), paint)
            SketchTool.OVAL -> canvas.drawOval(min(p0.x, p1.x), min(p0.y, p1.y), max(p0.x, p1.x), max(p0.y, p1.y), paint)
        }
    }
    canvas.restoreToCount(layer)
    return bitmap
}

private fun Color.toArgbInt(): Int = this.toArgb()

/** What a live session listens to. Everything is optional, so the offline pad uses none of it. */
class SketchHooks(
    /** A stroke is finished. */
    val onStroke: (SketchStroke) -> Unit = {},
    /** A stroke is in progress: [fromIndex] is the first point not yet sent. */
    val onLive: (SketchStroke, Int) -> Unit = { _, _ -> },
    val onUndo: () -> Unit = {},
    val onClear: () -> Unit = {},
    val onPaper: (SketchPaper) -> Unit = {}
)

fun SketchStroke.toMessage(session: String, size: androidx.compose.ui.unit.IntSize, op: String, from: Int = 0): com.mucephei.app.sync.SketchMsg {
    val w = size.width.coerceAtLeast(1).toFloat()
    val h = size.height.coerceAtLeast(1).toFloat()
    val flat = ArrayList<Float>(points.size * 2)
    for (i in from until points.size) {
        flat.add(points[i].x / w)
        flat.add(points[i].y / h)
    }
    return com.mucephei.app.sync.SketchMsg(session, op, tool.name, color.toArgbInt(), widthPx / w, flat)
}

/** Applies what the other person drew; positions and widths are fractions of the page, so screens may differ. */
fun SketchState.applyRemote(msg: com.mucephei.app.sync.SketchMsg) {
    val w = size.width.toFloat()
    val h = size.height.toFloat()
    fun points() = msg.pts.chunked(2).filter { it.size == 2 }.map { Offset(it[0] * w, it[1] * h) }
    fun stroke(pts: List<Offset>) = SketchStroke(
        runCatching { SketchTool.valueOf(msg.tool) }.getOrDefault(SketchTool.PEN),
        Color(msg.color), msg.width * w, pts, byPeer = true
    )
    when (msg.op) {
        "live_start" -> if (w > 0f) points().takeIf { it.isNotEmpty() }?.let { peerLive = stroke(it) }
        "live_add" -> peerLive?.let { cur -> peerLive = SketchStroke(cur.tool, cur.color, cur.widthPx, cur.points + points(), true) }
        "stroke" -> if (w > 0f) {
            peerLive = null
            points().takeIf { it.isNotEmpty() }?.let { add(stroke(it)) }
        }
        "undo" -> undoPeer()
        "clear" -> clear()
        "paper" -> paper = runCatching { SketchPaper.valueOf(msg.paper) }.getOrDefault(paper)
    }
}

/**
 * The drawing pad: a framed, fixed-shape page (the dashed border is the edge of what will be saved),
 * with pen, highlighter, eraser, line, arrow, rectangle and oval tools, a colour palette, brush sizes,
 * undo / redo / clear and a choice of paper.
 */
@Composable
fun SketchPad(
    state: SketchState,
    accent: Color,
    modifier: Modifier = Modifier,
    hooks: SketchHooks = SketchHooks(),
    /** Save the page as an attachment and leave drawing mode. */
    onDone: () -> Unit = {},
    /** Throw the page away and leave drawing mode. */
    onDiscard: () -> Unit = {},
    doneLabel: String = "Save drawing",
    discardLabel: String = "Discard"
) {
    val density = LocalDensity.current
    var live by remember { mutableStateOf<SketchStroke?>(null) }
    val swipeGuard = LocalCapsuleSwipeGuard.current
    val frameColor = MaterialTheme.colorScheme.onSurface
    val backing = MaterialTheme.colorScheme.surface.copy(alpha = 0.80f)

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // ---- Tools ----
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(backing)
                .padding(10.dp)
                .blockCapsuleSwipe()
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.horizontalScroll(rememberScrollState())
            ) {
                SketchTool.values().forEach { t ->
                    val on = state.tool == t
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (on) accent.copy(alpha = 0.30f) else Color.Transparent)
                            .border(1.dp, if (on) accent else frameColor.copy(alpha = 0.15f), RoundedCornerShape(14.dp))
                            .clickable { state.tool = t }
                    ) {
                        Icon(t.icon, contentDescription = t.label, tint = if (on) accent else frameColor.copy(alpha = 0.8f), modifier = Modifier.size(20.dp))
                    }
                }
                Spacer(modifier = Modifier.width(6.dp))
                SketchAction(Icons.AutoMirrored.Rounded.Undo, "Undo", state.canUndo, frameColor) { if (state.undo()) hooks.onUndo() }
                SketchAction(Icons.AutoMirrored.Rounded.Redo, "Redo", state.redoStack.isNotEmpty(), frameColor) { state.redo()?.let { hooks.onStroke(it) } }
                SketchAction(Icons.Rounded.DeleteSweep, "Clear", state.strokes.isNotEmpty(), Color(0xFFFF6B6B)) {
                    state.clear()
                    hooks.onClear()
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.horizontalScroll(rememberScrollState())
            ) {
                (listOf(accent) + PALETTE).forEach { c ->
                    val on = state.color == c
                    Box(
                        modifier = Modifier
                            .size(if (on) 32.dp else 28.dp)
                            .clip(CircleShape)
                            .background(c)
                            .border(if (on) 3.dp else 1.dp, if (on) frameColor else frameColor.copy(alpha = 0.3f), CircleShape)
                            .clickable { state.color = c }
                    )
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.horizontalScroll(rememberScrollState())
            ) {
                listOf(2f, 4f, 8f, 14f).forEach { w ->
                    val on = state.widthDp == w
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(if (on) accent.copy(alpha = 0.28f) else Color.Transparent)
                            .border(1.dp, if (on) accent else frameColor.copy(alpha = 0.15f), CircleShape)
                            .clickable { state.widthDp = w }
                    ) {
                        Box(modifier = Modifier.size((w + 4f).dp).clip(CircleShape).background(frameColor.copy(alpha = 0.85f)))
                    }
                }
                Spacer(modifier = Modifier.width(4.dp))
                Icon(Icons.Rounded.FormatColorFill, contentDescription = null, tint = frameColor.copy(alpha = 0.7f), modifier = Modifier.size(18.dp))
                SketchPaper.values().forEach { p ->
                    val on = state.paper == p
                    Text(
                        text = p.label,
                        style = HandwritingTypography.labelMedium,
                        color = if (on) accent else frameColor.copy(alpha = 0.7f),
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (on) accent.copy(alpha = 0.2f) else Color.Transparent)
                            .border(1.dp, if (on) accent else frameColor.copy(alpha = 0.15f), RoundedCornerShape(12.dp))
                            .clickable {
                                state.paper = p
                                hooks.onPaper(p)
                            }
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                    )
                }
            }
        }

        // ---- The page ----
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.75f)
                .clip(RoundedCornerShape(18.dp))
                .onSizeChanged { state.size = it }
        ) {
            Canvas(
                modifier = Modifier
                    .matchParentSize()
                    .blockCapsuleSwipe()
                    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                    .clipToBounds()
                    .pointerInput(state) {
                        fun clamp(o: Offset) = Offset(o.x.coerceIn(0f, size.width.toFloat()), o.y.coerceIn(0f, size.height.toFloat()))
                        fun newStroke(points: List<Offset>) = SketchStroke(
                            state.tool, state.color, with(density) { state.widthDp.dp.toPx() }, points
                        )
                        var sentUpTo = 0
                        var lastSentAt = 0L
                        detectDragGestures(
                            onDragStart = { o ->
                                swipeGuard?.locked = true
                                val p = clamp(o)
                                live = newStroke(listOf(p, p))
                                sentUpTo = 0
                                lastSentAt = 0L
                            },
                            onDrag = { change, _ ->
                                change.consume()
                                val cur = live ?: return@detectDragGestures
                                val p = clamp(change.position)
                                val next = when (cur.tool) {
                                    SketchTool.PEN, SketchTool.HIGHLIGHTER, SketchTool.ERASER ->
                                        SketchStroke(cur.tool, cur.color, cur.widthPx, cur.points + p)
                                    else -> SketchStroke(cur.tool, cur.color, cur.widthPx, listOf(cur.points.first(), p))
                                }
                                live = next
                                // Stream the stroke to a live partner about 20 times a second.
                                val now = android.os.SystemClock.uptimeMillis()
                                if (now - lastSentAt >= 50L) {
                                    lastSentAt = now
                                    hooks.onLive(next, sentUpTo)
                                    sentUpTo = if (next.tool == SketchTool.PEN || next.tool == SketchTool.HIGHLIGHTER || next.tool == SketchTool.ERASER) next.points.size else 0
                                }
                            },
                            onDragEnd = {
                                live?.let { s ->
                                    state.add(s)
                                    hooks.onStroke(s)
                                }
                                live = null
                                swipeGuard?.locked = false
                            },
                            onDragCancel = {
                                live = null
                                swipeGuard?.locked = false
                            }
                        )
                    }
                    .pointerInput(state) {
                        detectTapGestures { o ->
                            // A tap leaves a dot (pen, highlighter, eraser).
                            if (state.tool == SketchTool.PEN || state.tool == SketchTool.HIGHLIGHTER || state.tool == SketchTool.ERASER) {
                                val dot = SketchStroke(state.tool, state.color, with(density) { state.widthDp.dp.toPx() }, listOf(o))
                                state.add(dot)
                                hooks.onStroke(dot)
                            }
                        }
                    }
            ) {
                state.paper.color?.let { drawRect(it) }
                state.strokes.forEach { drawSketchStroke(it) }
                state.peerLive?.let { drawSketchStroke(it) }
                live?.let { drawSketchStroke(it) }
            }
            // The edge of the page: everything inside this frame is saved, nothing outside is drawn.
            Canvas(modifier = Modifier.matchParentSize()) {
                val inset = 1.5.dp.toPx()
                drawRoundRect(
                    color = frameColor.copy(alpha = 0.55f),
                    topLeft = Offset(inset, inset),
                    size = Size(size.width - inset * 2, size.height - inset * 2),
                    cornerRadius = CornerRadius(18.dp.toPx()),
                    style = Stroke(width = 2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(18f, 12f)))
                )
            }
        }

        // ---- Finish ----
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            GlassButton(
                text = discardLabel,
                onClick = onDiscard,
                modifier = Modifier.weight(1f)
            )
            GlassButton(
                text = if (state.isEmpty) "Close" else doneLabel,
                filled = !state.isEmpty,
                onClick = onDone,
                modifier = Modifier.weight(1.6f)
            )
        }
    }
}

@Composable
private fun SketchAction(icon: ImageVector, label: String, enabled: Boolean, tint: Color, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(40.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Icon(icon, contentDescription = label, tint = tint.copy(alpha = if (enabled) 0.95f else 0.3f), modifier = Modifier.size(22.dp))
    }
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun SketchPadPreview() {
    SketchPad(
        state = androidx.compose.runtime.remember { SketchState() },
        accent = androidx.compose.ui.graphics.Color(0xFFE8A25C)
    )
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun SketchActionPreview() {
    SketchAction(
        icon = androidx.compose.material.icons.Icons.Default.Add,
        label = "Preview",
        enabled = true,
        tint = androidx.compose.ui.graphics.Color(0xFFE8A25C),
        onClick = {}
    )
}

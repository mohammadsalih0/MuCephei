package com.mucephei.app.ui.intro

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.mucephei.app.theme.HandwritingTypography
import com.mucephei.app.theme.glassGlow
import com.mucephei.app.theme.glassRim
import com.mucephei.app.ui.components.glassAccent
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

// ---------------------------------------------------------------------------------------------
// Shared state: lets the tutorial find (and blur) the Oasis bottom toolbar, which lives in another composable.
// ---------------------------------------------------------------------------------------------

/**
 * Where the Oasis toolbar is, and whether it should currently be blurred. The toolbar reports its bounds through
 * [swipeTutorialAnchor]; the overlay reads them to cut the toolbar out of the dimming and to place the hand on it.
 */
class SwipeTutorialState {
    /** Bounds of the toolbar pane in root coordinates, or null while Oasis is not on screen. */
    var oasisBarBounds by mutableStateOf<Rect?>(null)
    var oasisBarCorner by mutableStateOf(30.dp)

    /** True while the Oasis tip is showing: the toolbar blurs instead of dimming. */
    var oasisBarBlurred by mutableStateOf(false)
}

val LocalSwipeTutorial = staticCompositionLocalOf<SwipeTutorialState?> { null }

/**
 * Put this on the Oasis toolbar pane. It reports the pane's bounds to the tutorial and blurs the pane while the Oasis
 * tip is up. Blur needs Android 12+; on older versions the toolbar is simply left sharp (it is still not dimmed).
 */
@Composable
fun Modifier.swipeTutorialAnchor(corner: Dp): Modifier {
    val state = LocalSwipeTutorial.current ?: return this
    val blur by animateDpAsState(if (state.oasisBarBlurred) 7.dp else 0.dp, tween(450), label = "tutorialBarBlur")
    DisposableEffect(state) { onDispose { state.oasisBarBounds = null } }
    val reporting = this.onGloballyPositioned { coords ->
        val r = coords.boundsInRoot()
        if (state.oasisBarBounds != r) state.oasisBarBounds = r
        if (state.oasisBarCorner != corner) state.oasisBarCorner = corner
    }
    return if (blur > 0.1.dp) reporting.blur(blur, BlurredEdgeTreatment.Unbounded) else reporting
}

// ---------------------------------------------------------------------------------------------
// Motion shared by both tips
// ---------------------------------------------------------------------------------------------

private class SwipeMotion(
    /** -1 (hand at the left end) ... +1 (hand at the right end), easing at both ends like a real swipe. */
    val swipe: State<Float>,
    /** 0 -> 1, restarts: drives the breathing and the ripples. */
    val pulse: State<Float>
)

@Composable
private fun rememberSwipeMotion(): SwipeMotion {
    val t = rememberInfiniteTransition(label = "swipeTutorial")
    val swipe = t.animateFloat(
        initialValue = -1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1300, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "swipe"
    )
    val pulse = t.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1800, easing = LinearEasing), RepeatMode.Restart),
        label = "pulse"
    )
    return remember(swipe, pulse) { SwipeMotion(swipe, pulse) }
}

/** Frosted glass: soft coloured halo, translucent white gradient, specular rim. Independent of the Glassify setting. */
private fun Modifier.tutorialGlass(corner: Dp, accent: Color): Modifier {
    val shape = RoundedCornerShape(corner)
    return this
        .glassGlow(corner, accent, blur = 22.dp, dy = 4.dp, alpha = 0.32f)
        .background(
            Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.22f), Color.White.copy(alpha = 0.08f))),
            shape
        )
        .glassRim(corner, strokeWidth = 1.2.dp, tint = accent, rimAlpha = 0.65f, intensity = 0.6f)
}

// ---------------------------------------------------------------------------------------------
// Tip 1: Capsule
// ---------------------------------------------------------------------------------------------

/**
 * Capsule tip: the screen is dimmed, a glass half circle pulses at each edge (left = Haven, right = Oasis), and in the
 * middle a glass card says what to do, with a double arrow under it and a hand sliding left and right along it.
 */
@Composable
fun CapsuleSwipeTutorial(visible: Boolean, modifier: Modifier = Modifier) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(500)),
        exit = fadeOut(tween(350)),
        modifier = modifier.fillMaxSize()
    ) {
        val accent = glassAccent()
        val motion = rememberSwipeMotion()
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val depth = maxWidth * 0.26f
            // The dim layer.
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.58f)))

            EdgeHalfCircles(motion, accent, Modifier.fillMaxSize())
            EdgeLabel(motion, isLeft = true, label = "Haven", depth = depth, modifier = Modifier.align(Alignment.CenterStart))
            EdgeLabel(motion, isLeft = false, label = "Oasis", depth = depth, modifier = Modifier.align(Alignment.CenterEnd))

            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 250.dp)
                        .tutorialGlass(28.dp, accent)
                        .padding(horizontal = 22.dp, vertical = 22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        "Swipe across the screen",
                        style = HandwritingTypography.titleSmall,
                        color = Color.White,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "to reach Haven or Oasis",
                        style = HandwritingTypography.labelMedium,
                        color = Color.White.copy(alpha = 0.78f),
                        textAlign = TextAlign.Center
                    )
                }
                Spacer(Modifier.height(26.dp))
                SwipeGestureDemo(motion, accent, Modifier.width(250.dp))
            }
        }
    }
}

@Composable
private fun EdgeHalfCircles(motion: SwipeMotion, accent: Color, modifier: Modifier) {
    Canvas(modifier) {
        val s = motion.swipe.value
        val p = motion.pulse.value
        // A slow breathing in and out, so the edges feel alive even when the hand is at rest.
        val breathe = (sin(p * 2f * PI.toFloat()) * 0.5f + 0.5f)
        val depth = size.width * 0.26f + size.width * 0.025f * breathe
        val radius = size.width * 0.59f
        val cy = size.height / 2f
        // The half circle on the side the hand is heading towards lights up.
        glassHalf(true, depth, radius, cy, accent, focus = max(0f, -s), pulse = p)
        glassHalf(false, depth, radius, cy, accent, focus = max(0f, s), pulse = p)
    }
}

/** One glass half circle poking in from a screen edge: frosted fill, bright rim, faint halo, outward-going ripples. */
private fun DrawScope.glassHalf(
    isLeft: Boolean,
    depth: Float,
    radius: Float,
    cy: Float,
    accent: Color,
    focus: Float,
    pulse: Float
) {
    val cx = if (isLeft) depth - radius else size.width - depth + radius
    val center = Offset(cx, cy)
    val dp = density

    // Faux halo: a few wide, very faint rings (a real blur is not needed for a glow this soft).
    for (i in 1..4) {
        drawCircle(
            color = accent.copy(alpha = (0.10f + 0.14f * focus) * (1f - i / 5f)),
            radius = radius + i * 5f * dp,
            center = center,
            style = Stroke(width = 5f * dp)
        )
    }
    // Frosted body: nearly clear in the middle, brighter towards the rim.
    drawCircle(
        brush = Brush.radialGradient(
            0.0f to Color.White.copy(alpha = 0.06f),
            0.78f to Color.White.copy(alpha = 0.12f),
            1.0f to Color.White.copy(alpha = 0.28f + 0.14f * focus),
            center = center,
            radius = radius
        ),
        radius = radius,
        center = center
    )
    // Rims.
    drawCircle(Color.White.copy(alpha = 0.6f), radius, center, style = Stroke(1.5f * dp))
    drawCircle(accent.copy(alpha = 0.35f + 0.40f * focus), radius - 3f * dp, center, style = Stroke(2f * dp))
    // Two ripples travelling towards the middle of the screen: "something is that way".
    for (k in 0..1) {
        val ph = (pulse + k * 0.5f) % 1f
        drawCircle(
            color = accent.copy(alpha = 0.40f * (1f - ph)),
            radius = radius + ph * size.width * 0.16f,
            center = center,
            style = Stroke(2f * dp)
        )
    }
}

@Composable
private fun EdgeLabel(motion: SwipeMotion, isLeft: Boolean, label: String, depth: Dp, modifier: Modifier) {
    Column(
        modifier = modifier.width(depth).height(120.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = if (isLeft) Icons.Rounded.ChevronLeft else Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(28.dp).graphicsLayer {
                // The chevron leans towards its edge while the hand is heading that way.
                val focus = if (isLeft) max(0f, -motion.swipe.value) else max(0f, motion.swipe.value)
                translationX = (if (isLeft) -1f else 1f) * 7.dp.toPx() * focus
            }
        )
        Text(label, style = HandwritingTypography.labelMedium, color = Color.White)
    }
}

// ---------------------------------------------------------------------------------------------
// Tip 2: Oasis
// ---------------------------------------------------------------------------------------------

/**
 * Oasis tip: everything is dimmed except the bottom toolbar, which stays bright (and blurred, see
 * [swipeTutorialAnchor]). A glass card above it explains the gesture; the double arrow and the sliding hand sit
 * on the toolbar itself.
 */
@Composable
fun OasisSwipeTutorial(
    visible: Boolean,
    barBounds: Rect?,
    barCorner: Dp,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(500)),
        exit = fadeOut(tween(350)),
        modifier = modifier.fillMaxSize()
    ) {
        val accent = glassAccent()
        val motion = rememberSwipeMotion()
        val density = LocalDensity.current
        var origin by remember { mutableStateOf(Offset.Zero) }
        BoxWithConstraints(
            Modifier.fillMaxSize().onGloballyPositioned { origin = it.positionInRoot() }
        ) {
            val wPx = with(density) { maxWidth.toPx() }
            val hPx = with(density) { maxHeight.toPx() }
            // The toolbar's rectangle in this overlay's own coordinates (a sensible guess until it is measured).
            val hole: Rect = barBounds?.translate(-origin) ?: with(density) {
                Rect(10.dp.toPx(), hPx - 116.dp.toPx(), wPx - 10.dp.toPx(), hPx - 40.dp.toPx())
            }
            val cornerPx = with(density) { barCorner.toPx() }

            // Dim everything except the toolbar, and ring the toolbar so the eye lands on it.
            Canvas(Modifier.fillMaxSize()) {
                val path = Path().apply {
                    fillType = PathFillType.EvenOdd
                    addRect(Rect(0f, 0f, size.width, size.height))
                    addRoundRect(RoundRect(hole, CornerRadius(cornerPx)))
                }
                drawPath(path, Color.Black.copy(alpha = 0.58f))
                val breathe = sin(motion.pulse.value * 2f * PI.toFloat()) * 0.5f + 0.5f
                drawRoundRect(
                    color = accent.copy(alpha = 0.35f + 0.35f * breathe),
                    topLeft = hole.topLeft,
                    size = hole.size,
                    cornerRadius = CornerRadius(cornerPx),
                    style = Stroke(1.5.dp.toPx())
                )
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.30f),
                    topLeft = hole.topLeft,
                    size = hole.size,
                    cornerRadius = CornerRadius(cornerPx),
                    style = Stroke(0.8.dp.toPx())
                )
            }

            // Explanation card, resting on top of the toolbar.
            val gapAboveBar = with(density) { (hPx - hole.top).toDp() } + 16.dp
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = gapAboveBar, start = 20.dp, end = 20.dp)
                    .widthIn(max = 320.dp)
                    .tutorialGlass(26.dp, accent)
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    "Swipe across the toolbar",
                    style = HandwritingTypography.titleSmall,
                    color = Color.White,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    "to reach Capsule or Haven",
                    style = HandwritingTypography.labelMedium,
                    color = Color.White.copy(alpha = 0.78f),
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("‹  Capsule", style = HandwritingTypography.labelMedium, color = accent)
                    Text("Haven  ›", style = HandwritingTypography.labelMedium, color = accent)
                }
            }

            // Arrow and hand ride on the toolbar itself.
            SwipeGestureDemo(
                motion = motion,
                accent = accent,
                modifier = Modifier
                    .offset {
                        IntOffset(
                            (hole.left + 12.dp.toPx()).roundToInt(),
                            (hole.center.y - 18.dp.toPx()).roundToInt()
                        )
                    }
                    .width(with(density) { (hole.width - 24.dp.toPx()).toDp() })
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// The double arrow with the sliding hand (used by both tips)
// ---------------------------------------------------------------------------------------------

/** A dashed double-headed arrow with a hand that slides left and right under it, leaving a bright trail. */
@Composable
private fun SwipeGestureDemo(motion: SwipeMotion, accent: Color, modifier: Modifier = Modifier) {
    var widthPx by remember { mutableStateOf(0) }
    Box(modifier.height(76.dp).onSizeChanged { widthPx = it.width }) {
        Canvas(Modifier.fillMaxWidth().height(22.dp)) {
            val y = 10.dp.toPx()
            val margin = 4.dp.toPx()
            val head = 9.dp.toPx()
            val stroke = 3.dp.toPx()
            val s = motion.swipe.value
            val cx = size.width / 2f
            val travel = size.width / 2f - 34.dp.toPx()
            val tx = cx + s * travel

            // Dashed shaft.
            drawLine(
                color = Color.White.copy(alpha = 0.85f),
                start = Offset(margin + head, y),
                end = Offset(size.width - margin - head, y),
                strokeWidth = stroke,
                cap = StrokeCap.Round,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(10.dp.toPx(), 9.dp.toPx()))
            )
            // Arrow heads; the one the hand is heading towards glows.
            fun headPath(left: Boolean): Path = Path().apply {
                val x0 = if (left) margin else size.width - margin
                val dx = if (left) head else -head
                moveTo(x0 + dx, y - head * 0.8f)
                lineTo(x0, y)
                lineTo(x0 + dx, y + head * 0.8f)
            }
            val round = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round)
            drawPath(headPath(true), Color.White.copy(alpha = 0.55f + 0.45f * max(0f, -s)), style = round)
            drawPath(headPath(false), Color.White.copy(alpha = 0.55f + 0.45f * max(0f, s)), style = round)

            // Bright trail from the middle to the fingertip, and the touch point with its ripple.
            drawLine(accent.copy(alpha = 0.9f), Offset(cx, y), Offset(tx, y), 4.dp.toPx(), StrokeCap.Round)
            val ph = motion.pulse.value
            drawCircle(accent.copy(alpha = 0.55f * (1f - ph)), 5.dp.toPx() + 16.dp.toPx() * ph, Offset(tx, y))
            drawCircle(Color.White, 5.dp.toPx(), Offset(tx, y))
        }
        Icon(
            imageVector = Icons.Rounded.TouchApp,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 16.dp)
                .size(46.dp)
                .graphicsLayer {
                    val travel = widthPx / 2f - 34.dp.toPx()
                    val s = motion.swipe.value
                    translationX = s * travel
                    // Leans a little into the direction of travel, like a finger being dragged.
                    rotationZ = s * 8f
                    val speed = 1f - abs(s)            // fastest in the middle, still at the ends
                    val press = 1f - 0.06f * speed     // a tiny press while it is moving
                    scaleX = press
                    scaleY = press
                }
        )
    }
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun CapsuleSwipeTutorialPreview() {
    CapsuleSwipeTutorial(
        visible = true
    )
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun EdgeHalfCirclesPreview() {
    EdgeHalfCircles(
        motion = rememberSwipeMotion(),
        accent = androidx.compose.ui.graphics.Color(0xFFE8A25C),
        modifier = androidx.compose.ui.Modifier
    )
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun EdgeLabelPreview() {
    EdgeLabel(
        motion = rememberSwipeMotion(),
        isLeft = false,
        label = "Preview",
        depth = androidx.compose.ui.unit.Dp(16f),
        modifier = androidx.compose.ui.Modifier
    )
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun OasisSwipeTutorialPreview() {
    OasisSwipeTutorial(
        visible = true,
        barBounds = null,
        barCorner = androidx.compose.ui.unit.Dp(16f)
    )
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun SwipeGestureDemoPreview() {
    SwipeGestureDemo(
        motion = rememberSwipeMotion(),
        accent = androidx.compose.ui.graphics.Color(0xFFE8A25C)
    )
}

package com.mucephei.app.theme

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

private class Plume(val angle: Float, val tilt: Float, val speed: Float, val size: Float, val phase: Float, val heat: Float)

/**
 * The star as a shader (Android 13+). Everything here is procedural, so it costs no memory beyond the program:
 *  - a few giant convection cells (a handful of huge bright and dark patches, as on real red supergiants),
 *  - domain-warped mid-scale granulation with dark inter-cell lanes,
 *  - a finer layer (granule network, bright specks) that fades in only as the user zooms, so the default
 *    view stays cheap and zooming in is rewarded with real detail,
 *  - limb darkening and a pulse,
 *  - the extended atmosphere above the limb: lumpy chromospheric glow and rising plumes that reach about
 *    1.3 stellar radii (López Ariste et al. 2023; Wiesemeyer et al. 2026), fading by ~1.5 radii.
 */
private const val STAR_AGSL = """
uniform float2 uCenter;
uniform float uRadius;
uniform float uTime;
uniform float uYaw;
uniform float uPitch;
uniform float uPulse;
uniform float uDetail;

float hash(float3 p) {
    p = fract(p * 0.3183099 + 0.1);
    p *= 17.0;
    return fract(p.x * p.y * p.z * (p.x + p.y + p.z));
}
float noise(float3 x) {
    float3 i = floor(x);
    float3 f = fract(x);
    f = f * f * (3.0 - 2.0 * f);
    return mix(
        mix(mix(hash(i + float3(0.0, 0.0, 0.0)), hash(i + float3(1.0, 0.0, 0.0)), f.x),
            mix(hash(i + float3(0.0, 1.0, 0.0)), hash(i + float3(1.0, 1.0, 0.0)), f.x), f.y),
        mix(mix(hash(i + float3(0.0, 0.0, 1.0)), hash(i + float3(1.0, 0.0, 1.0)), f.x),
            mix(hash(i + float3(0.0, 1.0, 1.0)), hash(i + float3(1.0, 1.0, 1.0)), f.x), f.y),
        f.z);
}
float fbm(float3 p) {
    float a = 0.5;
    float s = 0.0;
    for (int i = 0; i < 4; i++) {
        s += a * noise(p);
        p *= 2.03;
        a *= 0.5;
    }
    return s;
}
float ridge(float3 p) {
    return 1.0 - abs(2.0 * noise(p) - 1.0);
}

half4 main(float2 fragCoord) {
    float2 q = (fragCoord - uCenter) / uRadius;
    float r2 = dot(q, q);
    float rr = sqrt(r2);
    if (rr > 1.55) return half4(0.0, 0.0, 0.0, 0.0);

    // ---- Extended atmosphere (outside and just under the limb) ----
    float3 atmos = float3(0.0);
    float atmosA = 0.0;
    if (rr > 0.985) {
        float h = max(rr - 1.0, 0.0);
        float2 dir = q / max(rr, 0.0001);
        float3 np = float3(dir * 2.4 + float2(uYaw * 1.3, uPitch * 1.3), uTime * 0.04);
        float lump = fbm(np);
        float plume = smoothstep(0.46, 0.78, lump);
        float reach = 0.05 + 0.27 * plume;
        float a = exp(-pow(h / reach, 1.4)) * (0.50 + 0.12 * uPulse);
        a *= 1.0 - smoothstep(0.38, 0.55, h);
        float3 hot = float3(1.0, 0.50, 0.20);
        float3 cool = float3(0.80, 0.10, 0.20);
        atmos = mix(hot, cool, clamp(h * 3.2, 0.0, 1.0)) * a;
        atmosA = a;
    }

    // ---- The disc ----
    float3 disc = float3(0.0);
    float discA = 0.0;
    if (rr < 1.0) {
        discA = 1.0 - smoothstep(0.985, 1.0, rr);
        float z = sqrt(max(1.0 - r2, 0.0));
        float3 n = float3(q.x, -q.y, z);

        // Undo the camera turn so the surface pattern is fixed to the star, not the screen.
        float cp = cos(uPitch);
        float sp = sin(uPitch);
        float y1 = n.y * cp + n.z * sp;
        float z1 = -n.y * sp + n.z * cp;
        float cy = cos(uYaw);
        float sy = sin(uYaw);
        float3 v = float3(n.x * cy - z1 * sy, y1, n.x * sy + z1 * cy);

        float giant = fbm(v * 1.5 + float3(uTime * 0.02, 0.0, uTime * 0.015));
        // Warp the mid scales by the giant cells so the lanes bend around them instead of looking like plain noise.
        float3 vw = v + 0.20 * float3(giant - 0.5, noise(v * 3.1 + 4.0) - 0.5, noise(v * 2.7 + 9.0) - 0.5);
        float mid = fbm(vw * 5.5 + float3(0.0, uTime * 0.05, 0.0));
        float lanes = smoothstep(0.30, 0.62, giant);
        float hotCell = smoothstep(0.56, 0.80, giant);
        float coolPatch = 1.0 - smoothstep(0.20, 0.34, giant);
        float net = pow(ridge(vw * 11.0 + float3(0.0, uTime * 0.07, 0.0)), 6.0);
        float fine = noise(vw * 22.0 + float3(uTime * 0.18, uTime * 0.11, 0.0));

        float heat = 0.46 * lanes + 0.30 * mid + 0.16 * fine + 0.14 * hotCell;
        heat = heat - 0.20 * net - 0.12 * coolPatch;
        if (uDetail > 0.01) {
            // Close-up layer: a second granule network, grain and bright faculae.
            float net2 = pow(ridge(vw * 31.0 + float3(uTime * 0.10, 0.0, uTime * 0.06)), 7.0);
            float grain = noise(vw * 64.0 + float3(uTime * 0.25, 0.0, 0.0));
            float fac = smoothstep(0.80, 0.97, noise(vw * 38.0 + 9.0));
            heat += uDetail * (0.10 * (grain - 0.5) - 0.16 * net2 + 0.14 * fac);
        }
        heat = clamp(heat * (0.94 + 0.12 * uPulse), 0.0, 1.0);

        float3 c0 = float3(0.20, 0.015, 0.035);
        float3 c1 = float3(0.62, 0.11, 0.07);
        float3 c2 = float3(0.96, 0.36, 0.14);
        float3 c3 = float3(1.00, 0.70, 0.34);
        float3 c4 = float3(1.00, 0.88, 0.60);
        float3 col = mix(c0, c1, smoothstep(0.0, 0.35, heat));
        col = mix(col, c2, smoothstep(0.30, 0.65, heat));
        col = mix(col, c3, smoothstep(0.62, 0.92, heat));
        col = mix(col, c4, smoothstep(0.90, 1.0, heat) * 0.6);

        // Limb darkening: the edge is cooler and redder than the middle.
        float limb = 0.30 + 0.70 * pow(z, 0.55);
        col *= limb;
        col = mix(col, col * float3(1.0, 0.55, 0.45), pow(1.0 - z, 2.0) * 0.7);
        disc = col * discA;
    }

    float3 outCol = disc + atmos * (1.0 - discA);
    float outA = discA + atmosA * (1.0 - discA);
    return half4(half3(outCol), half(outA));
}
"""

private val FACTS = listOf(
    "A red supergiant in Cepheus, among the largest stars known in our galaxy.",
    "Hundreds of times wider than the Sun: placed at its centre, it would swallow the orbit of Mars and reach into the asteroid belt.",
    "Herschel called it \u201Ca very fine deep garnet colour\u201D in 1783, and the name stuck.",
    "It swells and fades over months, a slow semi-regular heartbeat, and sheds gas into space as it does.",
    "Its distance is still debated: estimates run from about 1,300 to 2,800 light years.",
    "On the sky it sits at the edge of the glowing nebula IC 1396, but a 2026 study suggests the star may lie well in front of it.",
    "Hot gas plumes rise from its surface to about 1.3 stellar radii. Further out, dust forms and a wind of about 35 km/s carries it away.",
    "Herschel's far-infrared images show its dust cloud is lopsided, shaped by the star ploughing through the gas between the stars.",
    "With an initial mass of roughly 15\u201320 Suns, it is destined to end as a Type II supernova.",
    "Faintly visible to the naked eye from a dark sky, it glows like a drop of ember."
)

// ---- The real neighbourhood -------------------------------------------------------------------------------------

private const val KIND_NEBULA = 0
private const val KIND_TRUNK = 1
private const val KIND_O_STAR = 2
private const val KIND_CEPHEID = 3
private const val KIND_BRIGHT = 4
private const val KIND_RSG = 5
private const val KIND_CLUSTER = 6

/** Reference position: Mu Cephei, RA 21h43m30.5s, Dec +58\u00B046\u203248\u2033. */
private const val REF_RA_DEG = (21.0 + 43.0 / 60.0 + 30.5 / 3600.0) * 15.0
private const val REF_DEC_DEG = 58.0 + 46.0 / 60.0 + 48.0 / 3600.0

/** Sky objects stand at their true angular offsets from Mu Cephei, magnified [KDEG] so they fit a phone screen. */
private const val KDEG = 0.12f

private class SkyObj(
    val name: String, val sub: String, val kind: Int,
    raH: Int, raM: Double, decD: Int, decM: Double,
    val labelDx: Float, val labelDy: Float
) {
    val dx: Float
    val dy: Float
    val dz: Float
    init {
        val ra = (raH + raM / 60.0) * 15.0
        val dec = decD + decM / 60.0
        val east = (ra - REF_RA_DEG) * cos(Math.toRadians((dec + REF_DEC_DEG) / 2.0))
        val north = dec - REF_DEC_DEG
        // Sky charts put east on the left.
        val ux = (-east * KDEG).toFloat()
        val uy = (north * KDEG).toFloat()
        val inv = 1f / sqrt(ux * ux + uy * uy + 1f)
        dx = ux * inv; dy = uy * inv; dz = inv
    }
}

/*
 * Positions and distances from the literature: IC 1396 (Sh 2-131) is ionised by the O-type multiple star HD 206267
 * and holds the Elephant's Trunk globule (IC 1396A), about 925 pc away (Pelayo-Baldarrago et al. 2023). Delta
 * Cephei, the prototype Cepheid, and Alderamin lie far closer to us; VV Cephei and NGC 7160 are Cepheus OB2 members.
 */
private val SKY = listOf(
    SkyObj("IC 1396", "emission nebula \u00B7 ~3,000 ly", KIND_NEBULA, 21, 39.1, 57, 30.0, 6f, 50f),
    SkyObj("Elephant's Trunk", "IC 1396A \u00B7 dark globule", KIND_TRUNK, 21, 36.5, 57, 29.0, -4f, 14f),
    SkyObj("HD 206267", "O-type star lighting IC 1396", KIND_O_STAR, 21, 38.96, 57, 29.3, 10f, -6f),
    SkyObj("\u03B4 Cephei", "pulsating Cepheid \u00B7 ~890 ly", KIND_CEPHEID, 22, 29.2, 58, 24.9, 10f, 6f),
    SkyObj("Alderamin", "\u03B1 Cephei \u00B7 49 ly", KIND_BRIGHT, 21, 18.6, 62, 35.1, 10f, 6f),
    SkyObj("VV Cephei", "red supergiant binary", KIND_RSG, 21, 56.6, 63, 37.5, 10f, 6f),
    SkyObj("NGC 7160", "young cluster \u00B7 Cep OB2", KIND_CLUSTER, 21, 53.7, 62, 36.0, 10f, 6f)
)

// Filaments inside IC 1396: angle, distance (in nebula radii), size (in nebula radii).
private val NEBULA_BLOBS = floatArrayOf(
    0.4f, 0.55f, 0.32f, 1.7f, 0.62f, 0.26f, 2.6f, 0.50f, 0.34f, 3.5f, 0.66f, 0.24f,
    4.4f, 0.58f, 0.30f, 5.3f, 0.45f, 0.28f, 5.9f, 0.70f, 0.22f
)
private val CLUSTER_DOTS = floatArrayOf(
    -1f, 0.2f, 1.8f, 0.8f, -0.4f, 1.2f, 0.2f, -1f, 1.4f, 1.1f, 0.9f, 1.0f,
    -0.6f, -0.8f, 1.2f, 0.5f, 0.4f, 1.6f, -1.2f, -0.4f, 1.0f, 0.9f, -0.7f, 1.1f
)

private fun Float.coerce01() = if (this < 0f) 0f else if (this > 1f) 1f else this

/** Runs [block] only while the app is on screen (it is cancelled on stop and restarted on resume). */
private suspend fun runWhileStarted(lifecycle: Lifecycle?, block: suspend () -> Unit) {
    if (lifecycle == null) block() else lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { block() }
}

private fun android.content.Context.findLifecycle(): Lifecycle? {
    var c: android.content.Context = this
    while (c is android.content.ContextWrapper) {
        if (c is androidx.lifecycle.LifecycleOwner) return c.lifecycle
        c = c.baseContext
    }
    return null
}

/**
 * A full-screen, touchable Mu Cephei: drag to turn around the star, pinch to zoom, double-tap to reset.
 * The surface boils, mass-loss plumes drift off it, and the sky behind it shows the real neighbourhood
 * (IC 1396, the Elephant's Trunk, HD 206267, \u03B4 Cephei, Alderamin, VV Cephei, NGC 7160) at their true bearings.
 * It is drawn per frame, so it is only ever composed when the user asks for it, and it stops while the app is
 * in the background.
 */
@Composable
fun GarnetStarExplorer(onClose: () -> Unit) {
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        com.mucephei.app.util.HideStatusBarInDialog()
        ExplorerContent(onClose)
    }
}

@Composable
private fun ExplorerContent(onClose: () -> Unit) {
    var yaw by remember { mutableFloatStateOf(0.4f) }
    var pitch by remember { mutableFloatStateOf(0.25f) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var spinYaw by remember { mutableFloatStateOf(0.06f) }
    var spinPitch by remember { mutableFloatStateOf(0f) }
    var holding by remember { mutableStateOf(false) }
    var time by remember { mutableFloatStateOf(0f) }
    var factIndex by remember { mutableIntStateOf(0) }

    val lifecycle = LocalContext.current.findLifecycle()

    // One frame loop: time for the pulse, and inertia so a flick keeps turning and then settles to a slow drift.
    // It only runs while the app is on screen.
    LaunchedEffect(lifecycle) {
        runWhileStarted(lifecycle) {
            var last = 0L
            while (true) {
                androidx.compose.runtime.withFrameNanos { now ->
                    if (last != 0L) {
                        val dt = ((now - last) / 1_000_000_000f).coerceAtMost(0.05f)
                        time += dt
                        if (!holding) {
                            yaw += spinYaw * dt
                            pitch = (pitch + spinPitch * dt).coerceIn(-1.25f, 1.25f)
                            spinYaw += (0.06f - spinYaw) * min(1f, dt * 1.4f)
                            spinPitch *= (1f - min(1f, dt * 2.2f))
                        }
                    }
                    last = now
                }
            }
        }
    }
    LaunchedEffect(lifecycle) {
        runWhileStarted(lifecycle) {
            while (true) {
                kotlinx.coroutines.delay(6500)
                factIndex = (factIndex + 1) % FACTS.size
            }
        }
    }

    // Flat arrays: no per-star objects, nothing allocated while drawing.
    val stars = remember {
        val r = Random(88)
        val n = 560
        val a = FloatArray(n * 6)
        for (i in 0 until n) {
            val z = r.nextFloat() * 2f - 1f
            val ang = r.nextFloat() * 2f * PI.toFloat()
            val rad = sqrt(1f - z * z)
            val o = i * 6
            a[o] = rad * cos(ang); a[o + 1] = z; a[o + 2] = rad * sin(ang)
            a[o + 3] = 0.5f + r.nextFloat() * r.nextFloat() * 1.9f
            a[o + 4] = 0.25f + r.nextFloat() * 0.7f
            a[o + 5] = r.nextFloat()
        }
        a
    }
    val plumes = remember {
        val r = Random(21)
        List(14) {
            Plume(
                angle = r.nextFloat() * 2f * PI.toFloat(),
                tilt = (r.nextFloat() - 0.5f) * 1.6f,
                speed = 0.5f + r.nextFloat() * 0.9f,
                size = 0.6f + r.nextFloat() * 0.9f,
                phase = r.nextFloat(),
                heat = r.nextFloat()
            )
        }
    }
    // The shader needs Android 13; older phones (or any compile problem) fall back to painted cells.
    val shader = remember {
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            try { android.graphics.RuntimeShader(STAR_AGSL) } catch (e: Throwable) { null }
        } else null
    }
    // The painted fallback is only built when there is no shader.
    val fallback = remember(shader) { if (shader == null) buildFallbackCells() else null }

    val measurer = rememberTextMeasurer()
    val labels = remember {
        val big = TextStyle(fontSize = 11.sp)
        SKY.map { measurer.measure(AnnotatedString(it.name + "\n" + it.sub), big) }
    }
    val scratch = remember { FloatArray(3) }
    val tmpPath = remember { Path() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF03040B))
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, gestureZoom, _ ->
                    holding = true
                    yaw += pan.x * 0.0065f
                    // Drag up tips the star's top away from you, drag down brings it toward you.
                    pitch = (pitch + pan.y * 0.0065f).coerceIn(-1.25f, 1.25f)
                    spinYaw = pan.x * 0.0065f * 60f * 0.5f
                    spinPitch = pan.y * 0.0065f * 60f * 0.4f
                    zoom = (zoom * gestureZoom).coerceIn(0.55f, 3.2f)
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onDoubleTap = {
                        yaw = 0.4f; pitch = 0.25f; zoom = 1f; spinYaw = 0.06f; spinPitch = 0f
                    },
                    onPress = {
                        holding = true
                        tryAwaitRelease()
                        holding = false
                    }
                )
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawScene(time, yaw, pitch, zoom, stars, plumes, fallback, shader, labels, scratch, tmpPath)
        }

        // Header
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(start = 20.dp, end = 10.dp, top = 8.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("\u03BC Cephei", style = HandwritingTypography.headlineMedium, color = Color.White.copy(alpha = 0.95f))
                Text("Herschel's Garnet Star", style = HandwritingTypography.labelMedium, color = Color(0xFFFFB38A).copy(alpha = 0.85f))
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.10f))
                    .border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape)
                    .clickable(onClick = onClose)
            ) {
                Icon(Icons.Rounded.Close, contentDescription = "Close", tint = Color.White, modifier = Modifier.size(22.dp))
            }
        }

        // Fact card
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 22.dp, vertical = 22.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(Color(0xFF0E0A14).copy(alpha = 0.72f))
                    .border(1.dp, Color(0xFFFF8F6B).copy(alpha = 0.35f), RoundedCornerShape(22.dp))
                    .padding(horizontal = 18.dp, vertical = 14.dp)
            ) {
                AnimatedContent(
                    targetState = factIndex,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "fact"
                ) { i ->
                    Text(
                        text = FACTS[i],
                        style = HandwritingTypography.bodyMedium,
                        color = Color.White.copy(alpha = 0.92f)
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "Drag to look around \u00B7 pinch to zoom in \u00B7 double-tap to reset",
                style = HandwritingTypography.labelSmall,
                color = Color.White.copy(alpha = 0.5f)
            )
        }
    }
}

// ---- Painted fallback (Android 12 and older) --------------------------------------------------------------------

private class FallbackCells(val coarse: FloatArray, val fine: FloatArray)

private fun buildFallbackCells(): FallbackCells {
    fun make(seed: Int, n: Int, minS: Float, spanS: Float): FloatArray {
        val r = Random(seed)
        val a = FloatArray(n * 5)
        for (i in 0 until n) {
            val z = r.nextFloat() * 2f - 1f
            val ang = r.nextFloat() * 2f * PI.toFloat()
            val rad = sqrt(1f - z * z)
            val o = i * 5
            a[o] = rad * cos(ang); a[o + 1] = z; a[o + 2] = rad * sin(ang)
            a[o + 3] = minS + r.nextFloat() * spanS
            a[o + 4] = r.nextFloat()
        }
        return a
    }
    return FallbackCells(make(5, 150, 0.07f, 0.13f), make(9, 340, 0.018f, 0.03f))
}

// ---- Drawing ----------------------------------------------------------------------------------------------------

/** Turns a point by yaw then pitch into [out] (x, y, z). No allocation. */
private fun rot(x: Float, y: Float, z: Float, yaw: Float, pitch: Float, out: FloatArray) {
    val cy = cos(yaw); val sy = sin(yaw)
    val x1 = x * cy + z * sy
    val z1 = -x * sy + z * cy
    val cp = cos(pitch); val sp = sin(pitch)
    out[0] = x1
    out[1] = y * cp - z1 * sp
    out[2] = y * sp + z1 * cp
}

private fun DrawScope.starSpikes(o: Offset, len: Float, color: Color, width: Float) {
    drawLine(color, Offset(o.x - len, o.y), Offset(o.x + len, o.y), strokeWidth = width, cap = StrokeCap.Round)
    drawLine(color, Offset(o.x, o.y - len), Offset(o.x, o.y + len), strokeWidth = width, cap = StrokeCap.Round)
}

private fun DrawScope.glowDot(o: Offset, radius: Float, core: Color, halo: Color) {
    drawCircle(Brush.radialGradient(listOf(halo, Color.Transparent), o, radius * 4f), radius * 4f, o, blendMode = BlendMode.Plus)
    drawCircle(core, radius, o)
}

private fun DrawScope.drawSky(
    t: Float, yaw: Float, pitch: Float, zoom: Float, c: Offset, m: Float,
    labels: List<TextLayoutResult>, out: FloatArray, path: Path
) {
    val dp = density
    // Anchored so that at the default view each object stands at its true bearing from Mu Cephei.
    val yo = (yaw - 0.4f) * 0.55f
    val po = (pitch - 0.25f) * 0.55f
    val labelAlpha = (1f - (zoom - 1.5f) / 0.9f).coerce01()
    val w = size.width
    val h = size.height
    val degPx = KDEG * m * 1.15f

    for (i in SKY.indices) {
        val s = SKY[i]
        rot(s.dx, s.dy, s.dz, yo, po, out)
        if (out[2] < 0.2f) continue
        val o = Offset(c.x + out[0] * m * 1.15f, c.y - out[1] * m * 1.15f)
        // Generous margin: the nebula is about three degrees wide.
        val margin = degPx * 2.4f
        if (o.x < -margin || o.x > w + margin || o.y < -margin || o.y > h + margin) continue

        when (s.kind) {
            KIND_NEBULA -> {
                val r = degPx * 1.55f
                drawCircle(
                    Brush.radialGradient(
                        0f to Color.Transparent, 0.50f to Color(0xFFB02848).copy(alpha = 0.05f),
                        0.82f to Color(0xFFC03050).copy(alpha = 0.26f), 1f to Color.Transparent,
                        center = o, radius = r
                    ), r, o, blendMode = BlendMode.Plus
                )
                drawCircle(
                    Brush.radialGradient(listOf(Color(0xFFD04868).copy(alpha = 0.10f), Color.Transparent), o, r * 0.8f),
                    r * 0.8f, o, blendMode = BlendMode.Plus
                )
                var b = 0
                while (b < NEBULA_BLOBS.size) {
                    val ang = NEBULA_BLOBS[b]; val dist = NEBULA_BLOBS[b + 1] * r; val sz = NEBULA_BLOBS[b + 2] * r
                    val bo = Offset(o.x + cos(ang) * dist, o.y + sin(ang) * dist)
                    drawCircle(
                        Brush.radialGradient(listOf(Color(0xFFE05068).copy(alpha = 0.16f), Color.Transparent), bo, sz),
                        sz, bo, blendMode = BlendMode.Plus
                    )
                    b += 3
                }
            }
            KIND_TRUNK -> {
                // A curved dark finger of dust with a bright, ionised rim.
                val len = degPx * 0.7f
                path.reset()
                path.moveTo(o.x - len * 0.55f, o.y + len * 0.35f)
                path.quadraticBezierTo(o.x - len * 0.05f, o.y + len * 0.55f, o.x + len * 0.45f, o.y - len * 0.15f)
                drawPath(path, Color(0xFFFF7A5A).copy(alpha = 0.40f), style = Stroke(width = degPx * 0.20f, cap = StrokeCap.Round))
                drawPath(path, Color(0xFF07040A).copy(alpha = 0.88f), style = Stroke(width = degPx * 0.13f, cap = StrokeCap.Round))
            }
            KIND_O_STAR -> {
                glowDot(o, 2.4f * dp, Color(0xFFDDE8FF), Color(0xFF8FB4FF).copy(alpha = 0.55f))
                starSpikes(o, 9f * dp, Color(0xFFBFD4FF).copy(alpha = 0.5f), 0.8f * dp)
            }
            KIND_CEPHEID -> {
                // Delta Cephei brightens and fades every ~5.4 days; the loop here is just much faster.
                val k = 0.5f + 0.5f * sin(t * 1.4f)
                glowDot(o, (1.7f + 1.3f * k) * dp, Color(0xFFFFF1CC), Color(0xFFFFE2A0).copy(alpha = 0.25f + 0.35f * k))
                starSpikes(o, (6f + 5f * k) * dp, Color(0xFFFFEBC0).copy(alpha = 0.35f + 0.25f * k), 0.7f * dp)
            }
            KIND_BRIGHT -> {
                glowDot(o, 3.0f * dp, Color.White, Color(0xFFCFE0FF).copy(alpha = 0.5f))
                starSpikes(o, 12f * dp, Color.White.copy(alpha = 0.55f), 0.9f * dp)
            }
            KIND_RSG -> {
                glowDot(o, 2.6f * dp, Color(0xFFFFB27A), Color(0xFFFF5A3A).copy(alpha = 0.5f))
                drawCircle(Color(0xFF9FC4FF), 1.1f * dp, Offset(o.x + 5f * dp, o.y - 3f * dp))
            }
            KIND_CLUSTER -> {
                var d = 0
                while (d < CLUSTER_DOTS.size) {
                    drawCircle(
                        Color(0xFFDCE8FF).copy(alpha = 0.85f), CLUSTER_DOTS[d + 2] * 0.55f * dp,
                        Offset(o.x + CLUSTER_DOTS[d] * 5f * dp, o.y + CLUSTER_DOTS[d + 1] * 5f * dp)
                    )
                    d += 3
                }
            }
        }

        if (labelAlpha > 0.02f) {
            val lay = labels[i]
            val tl = when (s.kind) {
                KIND_NEBULA -> Offset(o.x - lay.size.width / 2f, o.y + degPx * 1.7f)
                else -> Offset(o.x + s.labelDx * dp, o.y + s.labelDy * dp)
            }
            drawText(lay, color = Color.White.copy(alpha = 0.62f * labelAlpha), topLeft = tl)
        }
    }
}

private fun DrawScope.drawScene(
    t: Float, yaw: Float, pitch: Float, zoom: Float,
    stars: FloatArray, plumes: List<Plume>, fallback: FallbackCells?, shader: Any?,
    labels: List<TextLayoutResult>, out: FloatArray, path: Path
) {
    val w = size.width
    val h = size.height
    val m = min(w, h)
    val c = Offset(w / 2f, h * 0.45f)
    val dp = density
    val pulse = (0.5f + 0.35f * sin(t * 1.35f) + 0.15f * sin(t * 0.52f + 1f)).coerceIn(0f, 1f)

    // --- Sky: nebula pools that follow the turn, then stars ---
    fun glow(dx: Float, dy: Float, dz: Float, rad: Float, color: Color, a: Float) {
        rot(dx, dy, dz, yaw * 0.6f, pitch * 0.6f, out)
        if (out[2] < -0.3f) return
        val o = Offset(c.x + out[0] * m * 0.9f, c.y - out[1] * m * 0.9f)
        drawCircle(Brush.radialGradient(listOf(color.copy(alpha = a), Color.Transparent), o, rad), rad, o)
    }
    glow(-0.7f, 0.4f, 0.6f, m * 0.8f, Color(0xFF8E1B3A), 0.30f)
    glow(0.8f, -0.3f, 0.5f, m * 0.7f, Color(0xFF3A2A7A), 0.28f)
    glow(0.1f, 0.8f, 0.5f, m * 0.5f, Color(0xFFB4412E), 0.16f)

    val n = stars.size / 6
    for (i in 0 until n) {
        val o6 = i * 6
        rot(stars[o6], stars[o6 + 1], stars[o6 + 2], yaw * 0.55f, pitch * 0.55f, out)
        if (out[2] < -0.15f) continue
        val x = c.x + out[0] * m * 1.15f
        val y = c.y - out[1] * m * 1.15f
        if (x < -10f || x > w + 10f || y < -10f || y > h + 10f) continue
        val tw = 0.55f + 0.45f * sin(t * (1.2f + stars[o6 + 5] * 3f) + stars[o6 + 5] * 20f)
        drawCircle(
            Color.White.copy(alpha = (stars[o6 + 4] * tw).coerceIn(0f, 1f)),
            stars[o6 + 3] * dp * (0.6f + 0.4f * out[2].coerceAtLeast(0f)), Offset(x, y)
        )
    }

    // --- The real neighbourhood ---
    drawSky(t, yaw, pitch, zoom, c, m, labels, out, path)

    val R = m * 0.20f * zoom
    val persp = 3.2f

    // --- Wide glow, drawn additively so it blooms ---
    val halo = R * (3.6f + 0.25f * pulse)
    drawCircle(Brush.radialGradient(
        listOf(Color(0xFFD1243F).copy(alpha = 0.30f + 0.10f * pulse), Color(0xFF7A1030).copy(alpha = 0.12f), Color.Transparent), c, halo
    ), halo, c, blendMode = BlendMode.Plus)

    // --- Ejected gas: red supergiants shed material in slow, lumpy clouds that swell and fade as they drift out ---
    fun drawPlumes(front: Boolean) {
        for (pl in plumes) {
            val life = ((pl.phase + t * 0.022f * pl.speed) % 1f)
            val dist = 1.12f + life * 2.1f
            val fade = sin(PI.toFloat() * life).coerceAtLeast(0f)
            val a = pl.angle + t * 0.015f
            val ct = cos(pl.tilt)
            rot(cos(a) * ct * dist, sin(pl.tilt) * dist, sin(a) * ct * dist, yaw, pitch, out)
            if ((out[2] >= 0f) != front) continue
            val k = persp / (persp - out[2])
            val o = Offset(c.x + out[0] * R * k, c.y - out[1] * R * k)
            val rr = R * (0.45f + life * 1.1f) * pl.size * k
            val tint = if (pl.heat > 0.5f) Color(0xFFFF7A3D) else Color(0xFFB3213C)
            drawCircle(
                Brush.radialGradient(listOf(tint.copy(alpha = 0.20f * fade), tint.copy(alpha = 0.07f * fade), Color.Transparent), o, rr),
                rr, o
            )
        }
    }
    drawPlumes(front = false)

    // --- The star ---
    val body = R * (1f + 0.015f * pulse)
    if (shader != null && android.os.Build.VERSION.SDK_INT >= 33) {
        val sh = shader as android.graphics.RuntimeShader
        // The fine surface layer only fades in once the user has zoomed in, so the default view stays cheap.
        val detail = ((zoom - 1.15f) / 1.35f).coerce01()
        sh.setFloatUniform("uCenter", c.x, c.y)
        sh.setFloatUniform("uRadius", body)
        sh.setFloatUniform("uTime", t)
        sh.setFloatUniform("uYaw", yaw + t * 0.05f)
        sh.setFloatUniform("uPitch", pitch)
        sh.setFloatUniform("uPulse", pulse)
        sh.setFloatUniform("uDetail", detail)
        // Radius 1.58x covers the shader's atmosphere out to 1.55 stellar radii.
        drawCircle(androidx.compose.ui.graphics.ShaderBrush(sh), body * 1.58f, c)
    } else if (fallback != null) {
        drawCircle(Brush.radialGradient(
            listOf(Color(0xFFFFB066), Color(0xFFE5502F), Color(0xFF9E1B2E), Color(0xFF4A0B1C)), c, body
        ), body, c)
        val spin = t * 0.05f
        var i = 0
        while (i < fallback.coarse.size) {
            val heat = fallback.coarse[i + 4]
            rot(fallback.coarse[i], fallback.coarse[i + 1], fallback.coarse[i + 2], yaw + spin, pitch, out)
            if (out[2] > 0.05f) {
                val boil = 0.5f + 0.5f * sin(t * (0.5f + heat) + heat * 30f)
                val rr = fallback.coarse[i + 3] * 1.7f * body * (0.45f + 0.55f * out[2]) * (0.85f + 0.25f * boil)
                val o = Offset(c.x + out[0] * body, c.y - out[1] * body)
                val col = if (heat * 0.6f + boil * 0.4f > 0.55f) Color(0xFFFFC27A) else Color(0xFF7A1226)
                drawCircle(Brush.radialGradient(listOf(col.copy(alpha = 0.5f * out[2]), Color.Transparent), o, rr), rr, o)
            }
            i += 5
        }
        i = 0
        while (i < fallback.fine.size) {
            val heat = fallback.fine[i + 4]
            rot(fallback.fine[i], fallback.fine[i + 1], fallback.fine[i + 2], yaw + spin, pitch, out)
            if (out[2] > 0.05f) {
                val flick = 0.5f + 0.5f * sin(t * (1.5f + heat * 2f) + heat * 40f)
                val o = Offset(c.x + out[0] * body, c.y - out[1] * body)
                val col = if (heat > 0.5f) Color(0xFFFFB766) else Color(0xFF5A0E1C)
                drawCircle(col.copy(alpha = 0.35f * out[2] * (0.5f + 0.5f * flick)), fallback.fine[i + 3] * body * (0.5f + 0.5f * out[2]), o)
            }
            i += 5
        }
        drawCircle(Brush.radialGradient(
            listOf(Color.Transparent, Color(0xFF1A0408).copy(alpha = 0.55f)), c, body
        ), body, c)
    }

    // Hot rim and chromosphere glow, additive.
    val rimR = body * 1.22f
    drawCircle(Brush.radialGradient(
        listOf(Color.Transparent, Color(0xFFFF7A4A).copy(alpha = 0.22f + 0.10f * pulse), Color.Transparent), c, rimR
    ), rimR, c, blendMode = BlendMode.Plus)

    drawPlumes(front = true)
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun GarnetStarExplorerPreview() {
    GarnetStarExplorer(
        onClose = {}
    )
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun ExplorerContentPreview() {
    ExplorerContent(
        onClose = {}
    )
}

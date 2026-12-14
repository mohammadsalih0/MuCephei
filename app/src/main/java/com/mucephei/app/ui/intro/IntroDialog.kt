package com.mucephei.app.ui.intro

import android.content.Context
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import com.mucephei.app.util.HideStatusBarInDialog
import com.mucephei.app.ai.HavenStyle
import com.mucephei.app.data.model.ThemePreset
import com.mucephei.app.theme.HandwritingTypography
import com.mucephei.app.theme.SceneryAnimation
import com.mucephei.app.theme.ThemePreferences
import com.mucephei.app.theme.glassCard
import com.mucephei.app.theme.glassPill
import com.mucephei.app.ui.components.GlassButton
import com.mucephei.app.ui.components.GlassChip
import com.mucephei.app.ui.components.GlassChoiceTile
import com.mucephei.app.ui.components.GlassSegmented
import com.mucephei.app.ui.components.GlassSwitchRow
import com.mucephei.app.ui.components.floatingBacking
import com.mucephei.app.ui.components.glassAccent
import com.mucephei.app.ui.screens.oasis.OasisSearch
import com.mucephei.app.util.DefaultBrowser
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What the person chose for setting up an AI model; Haven acts on it right after the introduction. */
enum class AiSetup { LATER, LOCAL_MODEL, REMOTE_KEY }

/** Stored in the same "app_hints" preferences the old swipe hints used. */
object IntroPrefs {
    private const val PREFS = "app_hints"
    private const val KEY_DONE = "intro_done_v1"

    /**
     * Master switch for the first-launch introduction. It is currently OFF, so fresh installs open the app
     * directly. All of the intro code is kept: set this back to true to bring it back on first run.
     */
    const val FIRST_LAUNCH_INTRO_ENABLED = false

    /** True when the intro should be shown automatically (enabled and not completed yet). */
    fun shouldAutoShow(context: Context): Boolean = FIRST_LAUNCH_INTRO_ENABLED && !isDone(context)

    fun isDone(context: Context): Boolean =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_DONE, false)

    fun setDone(context: Context, done: Boolean) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_DONE, done).apply()
    }
}

private enum class Step { CAPSULE_SCENE, CAPSULE_SETTINGS, HAVEN_SCENE, HAVEN_SETTINGS, OASIS_SCENE, OASIS_SETTINGS, DONE }

/** One tap-to-read story beat: the caption, and how far the scene has played when it is fully shown. */
private class Caption(val target: Float, val text: String)

private val CAPSULE_CAPTIONS = listOf(
    Caption(0.12f, "Far beyond the hills, under more stars than anyone could count, stood a cottage that time forgot."),
    Caption(0.30f, "Its walls crumbled and its roof gave way, but something small and bright still waited inside."),
    Caption(0.50f, "A time capsule, left behind to keep whatever is worth remembering. This is your Capsule."),
    Caption(0.75f, "Ideas, scraps of thought, little pieces of a life: one by one they drift in, and stay safe."),
    Caption(1.00f, "And the cottage? That is Haven, where the searcher returns after long journeys to make sense of what they found.")
)
private val HAVEN_CAPTIONS = listOf(
    Caption(0.22f, "Welcome to Haven. Out of the cold, the searcher steps inside at last."),
    Caption(0.42f, "The fire is lit, the lantern sways, and a small light stirs awake."),
    Caption(0.62f, "It listens while the searcher shares what the long road gave them."),
    Caption(0.82f, "Together they turn tangled findings into clear ideas."),
    Caption(1.00f, "Before the fire burns low, tell Haven how you like to be spoken to.")
)
private val OASIS_CAPTIONS = listOf(
    Caption(0.25f, "Past the cottage, the dunes rise and roll on under a burning sky."),
    Caption(0.50f, "The searcher climbs them, following the wind toward whatever is worth finding."),
    Caption(0.75f, "At last, palms appear on the horizon, and the glint of hidden water."),
    Caption(1.00f, "Here the whole world can be searched, and whatever is found travels home to Haven.")
)

/** How long a whole scene would take to play start to finish; each beat plays its share of it. */
private fun sceneMillis(step: Step) = when (step) {
    Step.CAPSULE_SCENE -> 17_000
    Step.HAVEN_SCENE -> 14_000
    Step.OASIS_SCENE -> 13_000
    else -> 0
}

/**
 * The first-run introduction. Three animated scenes (Capsule in the ruined cottage, Haven, Oasis), each followed by
 * a few questions about that place. Every scene and every set of questions has its own Skip button.
 *
 * The story moves when the person taps: each tap shows the next line, and the scene plays up to that point and
 * then waits, so there is no timer to race. A swipe tutorial (a hand) plays once for Capsule and Haven, and once
 * more for Oasis's address bar.
 *
 * Theme choices are applied live through [onPresetSelected] and [onAutoNightModeToggled]; everything else is
 * saved when the person taps Continue on that page. [onFinished] gets the AI setup the person asked for.
 */
@Composable
fun IntroDialog(
    onPresetSelected: (ThemePreset) -> Unit,
    onAutoNightModeToggled: (Boolean) -> Unit,
    onFinished: (AiSetup) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var step by remember { mutableStateOf(Step.CAPSULE_SCENE) }
    var beat by remember { mutableStateOf(0) }
    var aiSetup by remember { mutableStateOf(AiSetup.LATER) }
    var muted by remember { mutableStateOf(false) }
    val progress = remember { Animatable(0f) }

    remember {
        IntroSounds.start(context)
        muted = IntroSounds.muted
        0
    }
    DisposableEffect(Unit) { onDispose { IntroSounds.stopAll() } }

    val infinite = rememberInfiniteTransition(label = "introClock")
    val clock = infinite.animateFloat(
        initialValue = 0f,
        targetValue = 600f,
        animationSpec = infiniteRepeatable(tween(600_000, easing = LinearEasing)),
        label = "clock"
    )
    val tapPulse by infinite.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.9f,
        animationSpec = infiniteRepeatable(tween(1100), RepeatMode.Reverse),
        label = "tapPulse"
    )

    val kind = when (step) {
        Step.CAPSULE_SCENE, Step.CAPSULE_SETTINGS, Step.DONE -> SceneKind.CAPSULE
        Step.HAVEN_SCENE, Step.HAVEN_SETTINGS -> SceneKind.HAVEN
        Step.OASIS_SCENE, Step.OASIS_SETTINGS -> SceneKind.OASIS
    }
    val isScene = step == Step.CAPSULE_SCENE || step == Step.HAVEN_SCENE || step == Step.OASIS_SCENE
    val captions = when (step) {
        Step.CAPSULE_SCENE -> CAPSULE_CAPTIONS
        Step.HAVEN_SCENE -> HAVEN_CAPTIONS
        else -> OASIS_CAPTIONS
    }
    val lastBeat = isScene && beat >= captions.lastIndex

    fun next() {
        beat = 0
        step = when (step) {
            Step.CAPSULE_SCENE -> Step.CAPSULE_SETTINGS
            Step.CAPSULE_SETTINGS -> Step.HAVEN_SCENE
            Step.HAVEN_SCENE -> Step.HAVEN_SETTINGS
            Step.HAVEN_SETTINGS -> Step.OASIS_SCENE
            Step.OASIS_SCENE -> Step.OASIS_SETTINGS
            Step.OASIS_SETTINGS -> Step.DONE
            Step.DONE -> Step.DONE
        }
    }

    // A tap reads the next line. On the last line it moves on to the questions (finishing the scene first if it is
    // still playing).
    val onTap by rememberUpdatedState<() -> Unit> {
        if (isScene) {
            if (beat < captions.lastIndex) beat++
            else if (progress.value >= 0.99f) next()
            else scope.launch { progress.snapTo(1f) }
        }
    }

    // The scene plays up to the current line and waits there. Question pages show the finished scene.
    LaunchedEffect(step, beat) {
        if (isScene) {
            if (beat == 0) progress.snapTo(0f)
            val target = captions[beat.coerceIn(0, captions.lastIndex)].target
            val millis = ((target - progress.value).coerceAtLeast(0f) * sceneMillis(step)).toInt().coerceAtLeast(300)
            progress.animateTo(target, tween(millis, easing = LinearEasing))
        } else {
            progress.snapTo(1f)
        }
    }

    // Sounds follow how far the scene has played, so they stay in step with what is on screen however slowly
    // the person reads.
    LaunchedEffect(step) {
        when (step) {
            Step.CAPSULE_SCENE -> IntroSounds.loop(Ambience.WIND, 0.35f)
            Step.CAPSULE_SETTINGS -> IntroSounds.loop(Ambience.WIND, 0.2f)
            Step.HAVEN_SCENE -> {
                IntroSounds.stopLoop(Ambience.WIND)
                IntroSounds.loop(Ambience.HEARTH, 0.5f)
            }
            Step.HAVEN_SETTINGS -> IntroSounds.loop(Ambience.HEARTH, 0.3f)
            Step.OASIS_SCENE -> {
                IntroSounds.stopLoop(Ambience.HEARTH)
                IntroSounds.loop(Ambience.WIND, 0.5f)
            }
            Step.OASIS_SETTINGS -> {
                IntroSounds.loop(Ambience.WIND, 0.25f)
                IntroSounds.loop(Ambience.WATER, 0.25f)
            }
            Step.DONE -> {
                IntroSounds.stopLoop(Ambience.HEARTH)
                IntroSounds.stopLoop(Ambience.WATER)
                IntroSounds.stopLoop(Ambience.WIND)
            }
        }
        val cues: List<Pair<Float, () -> Unit>> = when (step) {
            Step.CAPSULE_SCENE -> listOf(
                0.05f to { IntroSounds.cue(Cue.PEBBLES, 0.5f) },
                0.31f to { IntroSounds.cue(Cue.LID_HISS, 0.5f) },
                0.52f to { IntroSounds.cue(Cue.PAPER, 0.6f) },
                0.64f to { IntroSounds.cue(Cue.PAPER, 0.6f) },
                0.78f to { IntroSounds.cue(Cue.LATCH, 0.7f) }
            )
            Step.HAVEN_SCENE -> listOf(
                0.03f to { IntroSounds.cue(Cue.WOOD_CREAK, 0.5f) },
                0.45f to { IntroSounds.cue(Cue.EMBER_POP, 0.5f) },
                0.66f to { IntroSounds.cue(Cue.EMBER_POP, 0.5f) }
            )
            Step.OASIS_SCENE -> listOf(
                0.03f to { IntroSounds.cue(Cue.FOOTSTEPS, 0.5f) },
                0.22f to { IntroSounds.cue(Cue.FOOTSTEPS, 0.5f) },
                0.46f to { IntroSounds.cue(Cue.FOOTSTEPS, 0.5f) },
                0.62f to { IntroSounds.loop(Ambience.WATER, 0.3f) }
            )
            else -> emptyList()
        }
        if (cues.isNotEmpty()) {
            delay(80) // let the scene rewind to its first frame before watching its progress
            val fired = HashSet<Float>()
            snapshotFlow { progress.value }.collect { v ->
                for ((at, action) in cues) if (at !in fired && v >= at) {
                    fired += at
                    action()
                }
            }
        }
    }

    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        // Full screen like the rest of the app: no status bar, drawing under the camera cut-out and the nav bar.
        HideStatusBarInDialog()
        FullScreenDialogWindow()
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .pointerInput(isScene) {
                    if (isScene) detectTapGestures { onTap() }
                }
        ) {
            IntroScene(kind = kind, progress = { progress.value }, clock = { clock.value })

            // Darken the lower part while questions are shown, so the glass panel reads clearly.
            if (!isScene) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f))))
                )
            }

            // Top bar: where we are, sound, skip. All of it is glass, like the floating controls in the app.
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .displayCutoutPadding()
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                val group = when (step) {
                    Step.CAPSULE_SCENE, Step.CAPSULE_SETTINGS -> 0
                    Step.HAVEN_SCENE, Step.HAVEN_SETTINGS -> 1
                    Step.OASIS_SCENE, Step.OASIS_SETTINGS -> 2
                    Step.DONE -> 3
                }
                val accent = glassAccent()
                Row(
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .height(40.dp)
                        .floatingBacking(20.dp)
                        .glassPill(cornerRadius = 20.dp, emphasis = 0.6f)
                        .padding(horizontal = 14.dp)
                ) {
                    repeat(3) { i ->
                        Box(
                            modifier = Modifier
                                .size(if (i == group) 10.dp else 7.dp)
                                .background(
                                    if (i <= group) accent else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f),
                                    CircleShape
                                )
                        )
                    }
                }
                Spacer(modifier = Modifier.weight(1f))
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(40.dp)
                        .floatingBacking(20.dp)
                        .glassPill(cornerRadius = 20.dp, emphasis = 0.6f)
                        .clip(CircleShape)
                        .clickable {
                            muted = !muted
                            IntroSounds.setMuted(muted)
                            // Un-muting restarts the ambience of the current place.
                            if (!muted) {
                                when (kind) {
                                    SceneKind.CAPSULE -> IntroSounds.loop(Ambience.WIND, 0.3f)
                                    SceneKind.HAVEN -> IntroSounds.loop(Ambience.HEARTH, 0.4f)
                                    SceneKind.OASIS -> IntroSounds.loop(Ambience.WIND, 0.4f)
                                }
                            }
                        }
                ) {
                    Icon(
                        imageVector = if (muted) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp,
                        contentDescription = if (muted) "Turn sound on" else "Turn sound off",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(22.dp)
                    )
                }
                if (isScene) {
                    Spacer(modifier = Modifier.width(10.dp))
                    GlassButton(text = "Skip", onClick = { next() })
                }
            }

            // Swipe tutorials: the Capsule/Haven swipe once, on the last line of the Capsule scene, and the
            // address-bar swipe once, on the last line of the Oasis scene. Haven has none of its own.
            SwipeHandHint(
                visible = step == Step.CAPSULE_SCENE && lastBeat,
                title = "Swipe between Capsule and Haven",
                subtitle = "Swipe left to reach Haven, and right to come back.",
                leftLabel = "Haven", rightLabel = "Capsule", trackLabel = "Capsule",
                modifier = Modifier.align(Alignment.Center)
            )
            SwipeHandHint(
                visible = step == Step.OASIS_SCENE && lastBeat,
                title = "Swipe the address toolbar",
                subtitle = "In Oasis, slide the toolbar at the bottom: left for Capsule, right for Haven.",
                leftLabel = "Capsule", rightLabel = "Haven", trackLabel = "https://",
                modifier = Modifier.align(Alignment.Center)
            )

            // Bottom glass panel
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 14.dp)
                    .widthIn(max = 520.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp)
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.78f), RoundedCornerShape(26.dp))
                    .glassCard(cornerRadius = 26.dp, emphasis = 1.0f)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                when (step) {
                    Step.CAPSULE_SCENE, Step.HAVEN_SCENE, Step.OASIS_SCENE -> {
                        Crossfade(targetState = beat, animationSpec = tween(450), label = "caption") { i ->
                            Text(
                                text = captions[i.coerceIn(0, captions.lastIndex)].text,
                                style = HandwritingTypography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.heightIn(min = 66.dp)
                            )
                        }
                        Text(
                            text = if (lastBeat) "Tap anywhere to continue" else "Tap anywhere for the next part",
                            style = HandwritingTypography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = tapPulse),
                            modifier = Modifier.align(Alignment.End)
                        )
                    }
                    Step.CAPSULE_SETTINGS -> CapsuleSettings(
                        onPreset = onPresetSelected,
                        onAutoNight = onAutoNightModeToggled,
                        onSkip = { next() },
                        onContinue = { next() }
                    )
                    Step.HAVEN_SETTINGS -> HavenSettings(
                        onSkip = { next() },
                        onContinue = { choice -> aiSetup = choice; next() }
                    )
                    Step.OASIS_SETTINGS -> OasisSettings(
                        onSkip = { next() },
                        onContinue = { next() }
                    )
                    Step.DONE -> {
                        Text(
                            text = "Your Capsule is ready.",
                            style = HandwritingTypography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Each place keeps its own settings, so you can change any of these choices later.",
                            style = HandwritingTypography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f)
                        )
                        GlassButton(
                            text = "Begin",
                            filled = true,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                IntroPrefs.setDone(context, true)
                                IntroSounds.stopAll()
                                onFinished(aiSetup)
                            }
                        )
                    }
                }
            }
        }
    }
}

/** Makes the dialog's own window as large as the screen, under the camera cut-out and the (transparent) bars. */
@Composable
private fun FullScreenDialogWindow() {
    val view = LocalView.current
    SideEffect {
        val window = (view.parent as? DialogWindowProvider)?.window ?: return@SideEffect
        window.setLayout(
            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
            android.view.ViewGroup.LayoutParams.MATCH_PARENT
        )
        WindowCompat.setDecorFitsSystemWindows(window, false)
        @Suppress("DEPRECATION")
        run {
            window.statusBarColor = android.graphics.Color.TRANSPARENT
            window.navigationBarColor = android.graphics.Color.TRANSPARENT
        }
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
    }
}

// ---- settings pages ------------------------------------------------------------------------------------------

@Composable
private fun SettingsFrame(
    title: String,
    subtitle: String,
    onSkip: () -> Unit,
    onContinue: () -> Unit,
    content: @Composable () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column {
            Text(title, style = HandwritingTypography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
            Text(
                subtitle,
                style = HandwritingTypography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
            )
        }
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.heightIn(max = 340.dp).verticalScroll(rememberScrollState())
        ) {
            content()
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GlassButton(text = "Skip", onClick = onSkip, modifier = Modifier.weight(1f))
            GlassButton(text = "Continue", onClick = onContinue, filled = true, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun Label(text: String) {
    Text(text, style = HandwritingTypography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
}

private val THEME_CHOICES = listOf(
    ThemePreset.OASIS to "Oasis (default)",
    ThemePreset.DESERT_DAWN to "Desert Dawn",
    ThemePreset.SANDS to "Canyon",
    ThemePreset.TOWERING_SANDS to "Sands",
    ThemePreset.SUNRISE to "Sunrise",
    ThemePreset.SUNSET to "Sunset",
    ThemePreset.SPRING to "Spring",
    ThemePreset.DAYLIGHT to "Daylight",
    ThemePreset.WINTER to "Winter",
    ThemePreset.TWILIGHT_GRADIENT to "Twilight",
    ThemePreset.DUSK to "Dusk",
    ThemePreset.BLUE_HOUR to "Blue Hour",
    ThemePreset.STARRY_NIGHT to "Starry Night",
    ThemePreset.NIGHT to "Night",
    ThemePreset.AURORA to "Aurora",
    ThemePreset.FIREFLIES to "Fireflies",
    ThemePreset.FARMHOUSE to "Farmhouse",
    ThemePreset.USHIRO to "Ushiro"
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CapsuleSettings(
    onPreset: (ThemePreset) -> Unit,
    onAutoNight: (Boolean) -> Unit,
    onSkip: () -> Unit,
    onContinue: () -> Unit
) {
    val context = LocalContext.current
    val prefs = remember { ThemePreferences(context) }
    var preset by remember { mutableStateOf(prefs.selectedPreset) }
    var auto by remember { mutableStateOf(prefs.autoNightModeEnabled) }
    var animate by remember { mutableStateOf(SceneryAnimation.enabled) }

    SettingsFrame(
        title = "Capsule",
        subtitle = "How should your notes look? Changes show right away.",
        onSkip = onSkip,
        onContinue = onContinue
    ) {
        Label("Theme")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            THEME_CHOICES.forEach { (p, name) ->
                GlassChip(text = name, selected = preset == p, onClick = { preset = p; onPreset(p) })
            }
        }
        GlassSwitchRow(
            title = "Switch automatically between day and night",
            subtitle = "After dark, daytime themes turn into Starry Night.",
            checked = auto,
            onCheckedChange = { auto = it; onAutoNight(it) }
        )
        GlassSwitchRow(
            title = "Animate the scenery",
            subtitle = "Clouds drift, stars twinkle, petals fall. Uses a little more battery.",
            checked = animate,
            onCheckedChange = { animate = it; SceneryAnimation.set(prefs, it) }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HavenSettings(onSkip: () -> Unit, onContinue: (AiSetup) -> Unit) {
    val context = LocalContext.current
    var length by remember { mutableStateOf(1) } // 0 concise, 1 balanced, 2 comprehensive
    var tone by remember { mutableStateOf(-1) }  // -1 no preference
    var setup by remember { mutableStateOf(AiSetup.LATER) }
    val lengths = listOf(HavenStyle.LENGTH_CONCISE, HavenStyle.LENGTH_BALANCED, HavenStyle.LENGTH_COMPREHENSIVE)
    val tones = listOf(
        "Scientific" to HavenStyle.TONE_SCIENTIFIC,
        "Emotional" to HavenStyle.TONE_EMOTIONAL,
        "Reflectional" to HavenStyle.TONE_REFLECTIONAL
    )

    SettingsFrame(
        title = "Haven",
        subtitle = "How should the AI companion talk to you?",
        onSkip = onSkip,
        onContinue = {
            HavenStyle.apply(context, lengths[length], tones.getOrNull(tone)?.second ?: "")
            onContinue(setup)
        }
    ) {
        Label("Responses")
        GlassSegmented(
            options = listOf("Concise", "Balanced", "Comprehensive"),
            selectedIndex = length,
            onSelect = { length = it }
        )
        Label("Tone")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            tones.forEachIndexed { i, (name, _) ->
                GlassChip(text = name, selected = tone == i, onClick = { tone = i })
            }
            GlassChip(text = "No preference", selected = tone == -1, onClick = { tone = -1 })
        }
        Label("AI model")
        GlassChoiceTile(
            title = "I have a local model file",
            subtitle = "Runs on this phone. Haven will ask you to pick the file.",
            selected = setup == AiSetup.LOCAL_MODEL,
            onClick = { setup = AiSetup.LOCAL_MODEL },
            modifier = Modifier.fillMaxWidth()
        )
        GlassChoiceTile(
            title = "I have a remote API key",
            subtitle = "Anthropic, Gemini, Mistral and others. Haven will open the connection form.",
            selected = setup == AiSetup.REMOTE_KEY,
            onClick = { setup = AiSetup.REMOTE_KEY },
            modifier = Modifier.fillMaxWidth()
        )
        GlassChoiceTile(
            title = "Set it up later",
            subtitle = "You can do it any time from Haven\u2019s settings.",
            selected = setup == AiSetup.LATER,
            onClick = { setup = AiSetup.LATER },
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OasisSettings(onSkip: () -> Unit, onContinue: () -> Unit) {
    val context = LocalContext.current
    val browserPrefs = remember { context.getSharedPreferences("oasis_browser_prefs", Context.MODE_PRIVATE) }
    var engine by remember { mutableStateOf(OasisSearch.engine(context)) }
    var askAi by remember { mutableStateOf(browserPrefs.getBoolean("show_floating_ask_ai", true)) }
    var pageFab by remember { mutableStateOf(browserPrefs.getBoolean("show_page_actions_fab", true)) }
    val alreadyDefault = remember { DefaultBrowser.isDefault(context) }
    var wantDefault by remember { mutableStateOf(alreadyDefault) }

    SettingsFrame(
        title = "Oasis",
        subtitle = "How do you like to search?",
        onSkip = onSkip,
        onContinue = {
            OasisSearch.setEngine(context, engine)
            browserPrefs.edit().putBoolean("show_floating_ask_ai", askAi).putBoolean("show_page_actions_fab", pageFab).apply()
            if (wantDefault && !alreadyDefault) DefaultBrowser.request(context)
            onContinue()
        }
    ) {
        Label("Favourite search engine")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OasisSearch.Engine.values().forEach { e ->
                GlassChip(text = e.label, selected = engine == e, onClick = { engine = e })
            }
        }
        GlassSwitchRow(
            title = "Show the \u201CAsk AI\u201D button",
            subtitle = "A small button over web pages that asks Haven\u2019s AI about the page.",
            checked = askAi,
            onCheckedChange = { askAi = it }
        )
        GlassSwitchRow(
            title = "Show the page-actions button",
            subtitle = "A round button over web pages: one tap for Reload, Find in page, Back and Share.",
            checked = pageFab,
            onCheckedChange = { pageFab = it }
        )
        GlassSwitchRow(
            title = "Make Oasis my default browser",
            subtitle = if (alreadyDefault) "Oasis already opens your web links." else "Android will ask you to confirm.",
            checked = wantDefault,
            onCheckedChange = { if (!alreadyDefault) wantDefault = it }
        )
    }
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun IntroDialogPreview() {
    IntroDialog(
        onPresetSelected = {},
        onAutoNightModeToggled = {},
        onFinished = {}
    )
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun FullScreenDialogWindowPreview() {
    FullScreenDialogWindow()
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun SettingsFramePreview() {
    SettingsFrame(
        title = "Preview",
        subtitle = "Preview",
        onSkip = {},
        onContinue = {},
        content = {}
    )
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun LabelPreview() {
    Label(
        text = "Preview"
    )
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun CapsuleSettingsPreview() {
    CapsuleSettings(
        onPreset = {},
        onAutoNight = {},
        onSkip = {},
        onContinue = {}
    )
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun HavenSettingsPreview() {
    HavenSettings(
        onSkip = {},
        onContinue = {}
    )
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun OasisSettingsPreview() {
    OasisSettings(
        onSkip = {},
        onContinue = {}
    )
}
